package com.example.ssh

import com.example.data.SettingsRepository
import com.example.model.ConnectionSettings
import com.example.model.ServerQueryResult
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.HostKey
import com.jcraft.jsch.HostKeyRepository
import com.jcraft.jsch.JSch
import com.jcraft.jsch.JSchException
import com.jcraft.jsch.Session
import com.jcraft.jsch.UserInfo
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.Security
import java.util.Properties
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.bouncycastle.jce.provider.BouncyCastleProvider

data class SshTestOutcome(
    val success: Boolean,
    val message: String,
    val latencyMs: Long,
    val hostFingerprint: String? = null,
)

/**
 * Executes SSH commands against the configured Minecraft server using modern JSch
 * (Ed25519 / RSA-SHA2 / ECDSA via BouncyCastle) and Trust-On-First-Use (TOFU) host key pinning.
 */
class SshClient(
    private val settingsRepository: SettingsRepository,
) {

    init {
        ensureBouncyCastleRegistered()
    }

    suspend fun testConnection(
        settings: ConnectionSettings,
        passphrase: String,
    ): SshTestOutcome = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val execOutcome = executeCommand(
            settings = settings,
            passphrase = passphrase,
            command = TEST_COMMAND,
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        execOutcome.fold(
            onSuccess = { output ->
                val trimmedStdout = output.stdout.trim()
                if (output.exitCode == 0 && trimmedStdout.contains("success", ignoreCase = true)) {
                    SshTestOutcome(
                        success = true,
                        message = "SSH connection succeeded (${elapsedMs} ms)",
                        latencyMs = elapsedMs,
                        hostFingerprint = output.hostFingerprint,
                    )
                } else {
                    val detail = output.stderr.trim().ifEmpty { trimmedStdout }
                        .ifEmpty { "Exit code ${output.exitCode}" }
                    SshTestOutcome(
                        success = false,
                        message = "SSH handshake completed, but test command failed: $detail",
                        latencyMs = elapsedMs,
                        hostFingerprint = output.hostFingerprint,
                    )
                }
            },
            onFailure = { error ->
                SshTestOutcome(
                    success = false,
                    message = formatFriendlyError(error),
                    latencyMs = elapsedMs,
                )
            },
        )
    }

    suspend fun runPlayerScript(
        settings: ConnectionSettings,
        passphrase: String,
    ): Result<ServerQueryResult> = withContext(Dispatchers.IO) {
        val command = CommandSanitizer.buildSafeExecCommand(
            scriptPath = settings.scriptPath,
            scriptName = settings.scriptName,
        ).getOrElse { return@withContext Result.failure(it) }

        val startMs = System.currentTimeMillis()
        val execOutcome = executeCommand(
            settings = settings,
            passphrase = passphrase,
            command = command,
        )
        val elapsedMs = System.currentTimeMillis() - startMs

        execOutcome.mapCatching { output ->
            val cleanStdout = PlayerOutputParser.stripFormatting(output.stdout).trim()
            val cleanStderr = PlayerOutputParser.stripFormatting(output.stderr).trim()
            val combinedText = cleanStdout.ifBlank { cleanStderr }
            val parsed = PlayerOutputParser.parse(combinedText)

            // If the script explicitly reports that the Minecraft server is stopped/not running,
            // surface that cleanly as a server-stopped state even when the script exits non-zero (e.g. exit=2).
            if (!parsed.isServerRunning) {
                return@mapCatching ServerQueryResult(
                    players = emptyList(),
                    onlineCount = 0,
                    maxPlayers = null,
                    summary = parsed.summary,
                    rawStdout = cleanStdout,
                    rawStderr = cleanStderr,
                    exitCode = output.exitCode,
                    latencyMs = elapsedMs,
                    timestampMillis = System.currentTimeMillis(),
                    hostFingerprint = output.hostFingerprint,
                    isServerRunning = false,
                )
            }

            // Allow non-zero semantic exit codes (e.g. exit=1 when players are online in watchdog scripts)
            // as long as stdout matched a recognized player-status format.
            if (output.exitCode != 0 && !parsed.matchedKnownFormat) {
                val errDetail = cleanStderr.ifEmpty {
                    cleanStdout.ifEmpty { "Script exited with code ${output.exitCode}." }
                }
                throw SshScriptException(
                    message = errDetail,
                    rawOutput = buildCombinedOutput(cleanStdout, cleanStderr),
                    exitCode = output.exitCode,
                )
            }

            ServerQueryResult(
                players = parsed.players,
                onlineCount = parsed.onlineCount,
                maxPlayers = parsed.maxPlayers,
                summary = parsed.summary,
                rawStdout = cleanStdout,
                rawStderr = cleanStderr,
                exitCode = output.exitCode,
                latencyMs = elapsedMs,
                timestampMillis = System.currentTimeMillis(),
                hostFingerprint = output.hostFingerprint,
                isServerRunning = true,
            )
        }
    }

    private suspend fun executeCommand(
        settings: ConnectionSettings,
        passphrase: String,
        command: String,
    ): Result<RawExecOutput> {
        val host = CommandSanitizer.validateHost(settings.serverIp)
            .getOrElse { return Result.failure(it) }
        val port = CommandSanitizer.validatePort(settings.port)
            .getOrElse { return Result.failure(it) }
        val username = CommandSanitizer.validateUsername(settings.username)
            .getOrElse { return Result.failure(it) }
        val privateKeyBytes = settingsRepository.resolvePrivateKeyBytes(settings)
            .getOrElse { return Result.failure(it) }

        val passphraseBytes = if (passphrase.isNotEmpty()) {
            passphrase.toByteArray(Charsets.UTF_8)
        } else {
            null
        }

        var session: Session? = null
        var channel: ChannelExec? = null

        return try {
            val jsch = JSch()
            val knownHosts = ensureKnownHostsFile(settingsRepository.knownHostsFile)
            jsch.setKnownHosts(knownHosts.absolutePath)

            jsch.addIdentity(
                "blockpulse_local_key",
                privateKeyBytes,
                null,
                passphraseBytes,
            )

            session = jsch.getSession(username, host, port).apply {
                val config = Properties().apply {
                    // TOFU: 'ask' prompts only on unknown hosts and rejects changed host keys
                    put("StrictHostKeyChecking", "ask")
                    put("PreferredAuthentications", "publickey")
                    put("HashKnownHosts", "no")
                }
                setConfig(config)
                userInfo = TofuUserInfo(jsch, host, port)
                timeout = READ_TIMEOUT_MS
            }

            session.connect(CONNECT_TIMEOUT_MS)

            val fingerprint = extractHostFingerprint(jsch, session)
            if (!fingerprint.isNullOrBlank()) {
                settingsRepository.updateTrustedHostFingerprint(
                    fingerprint = fingerprint,
                    host = host,
                    port = port,
                )
            }

            channel = (session.openChannel("exec") as ChannelExec).apply {
                setCommand(command)
                inputStream = null
            }

            val stdoutStream = ByteArrayOutputStream()
            val stderrStream = ByteArrayOutputStream()
            channel.setOutputStream(stdoutStream)
            channel.setErrStream(stderrStream)

            channel.connect(CONNECT_TIMEOUT_MS)

            val deadline = System.currentTimeMillis() + COMMAND_TIMEOUT_MS
            while (!channel.isClosed) {
                if (System.currentTimeMillis() > deadline) {
                    throw SocketTimeoutException("Remote script timed out after ${COMMAND_TIMEOUT_MS / 1000}s.")
                }
                Thread.sleep(POLL_INTERVAL_MS)
            }

            val stdout = stdoutStream.toByteArray().toString(Charsets.UTF_8)
            val stderr = stderrStream.toByteArray().toString(Charsets.UTF_8)

            Result.success(
                RawExecOutput(
                    stdout = stdout,
                    stderr = stderr,
                    exitCode = channel.exitStatus,
                    hostFingerprint = fingerprint,
                ),
            )
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            privateKeyBytes.fill(0)
            passphraseBytes?.fill(0)
            runCatching { channel?.disconnect() }
            runCatching { session?.disconnect() }
        }
    }

    private fun extractHostFingerprint(jsch: JSch, session: Session): String? {
        val hostKey: HostKey = session.hostKey ?: return null
        val type = hostKey.type ?: "SSH"
        val fp = hostKey.getFingerPrint(jsch)
        return "$type $fp"
    }

    private fun ensureKnownHostsFile(file: File): File {
        if (!file.exists()) {
            file.parentFile?.mkdirs()
            file.createNewFile()
        }
        return file
    }

    private fun buildCombinedOutput(stdout: String, stderr: String): String {
        return buildString {
            if (stdout.isNotBlank()) append(stdout.trim())
            if (stderr.isNotBlank()) {
                if (isNotEmpty()) append("\n\n")
                append(stderr.trim())
            }
        }
    }

    fun formatFriendlyError(error: Throwable): String {
        val raw = error.message.orEmpty()
        return when {
            error is SshScriptException -> raw
            error is UnknownHostException -> "Could not resolve host. Check the Server IP address."
            error is SocketTimeoutException || raw.contains("timeout", ignoreCase = true) ->
                "Connection timed out. Verify server IP, port, and firewall."
            raw.contains("HostKey has been changed", ignoreCase = true) ||
                raw.contains("REMOTE HOST IDENTIFICATION HAS CHANGED", ignoreCase = true) ->
                "Server host key changed! Reset the trusted host key in Settings only if you rebuilt the server."
            raw.contains("Auth fail", ignoreCase = true) ||
                raw.contains("USERAUTH fail", ignoreCase = true) ->
                "Authentication failed. Verify username, public key on server, and key passphrase."
            raw.contains("invalid privatekey", ignoreCase = true) ->
                "Private key could not be loaded. Check the key file format or passphrase."
            raw.contains("ECONNREFUSED", ignoreCase = true) ||
                raw.contains("Connection refused", ignoreCase = true) ->
                "Connection refused. Ensure SSH is running on the configured host and port."
            raw.contains("ENETUNREACH", ignoreCase = true) ||
                raw.contains("EHOSTUNREACH", ignoreCase = true) ->
                "Server is unreachable from this network."
            error is JSchException && raw.isNotBlank() -> "SSH error: $raw"
            raw.isNotBlank() -> raw
            else -> "SSH connection failed."
        }
    }

    /**
     * Trust-On-First-Use (TOFU) UserInfo: accepts unknown hosts once so JSch records
     * their host key into [known_hosts], while never overriding changed host keys.
     */
    private class TofuUserInfo(
        private val jsch: JSch,
        private val host: String,
        private val port: Int,
    ) : UserInfo {
        override fun getPassphrase(): String? = null
        override fun getPassword(): String? = null
        override fun promptPassword(message: String?): Boolean = false
        override fun promptPassphrase(message: String?): Boolean = false
        override fun showMessage(message: String?) = Unit

        override fun promptYesNo(message: String?): Boolean {
            val lookupHost = if (port == 22) host else "[$host]:$port"
            val existing = jsch.hostKeyRepository?.getHostKey(lookupHost, null)
            val isUnknownHost = existing == null || existing.isEmpty()
            val mentionsAuthenticity = message?.contains("authenticity of host", ignoreCase = true) == true ||
                message?.contains("are you sure you want to continue", ignoreCase = true) == true
            // Accept only first-time unknown hosts; never bypass a changed host key
            return isUnknownHost && mentionsAuthenticity
        }
    }

    private data class RawExecOutput(
        val stdout: String,
        val stderr: String,
        val exitCode: Int,
        val hostFingerprint: String?,
    )

    companion object {
        private const val TEST_COMMAND = "echo success"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 10_000
        private const val COMMAND_TIMEOUT_MS = 15_000L
        private const val POLL_INTERVAL_MS = 50L

        private val bcInitialized = AtomicBoolean(false)

        private fun ensureBouncyCastleRegistered() {
            if (bcInitialized.compareAndSet(false, true)) {
                runCatching {
                    // Replace Android's stripped legacy BC provider with full BouncyCastle
                    // at the end of the provider list so AndroidKeyStore & Conscrypt remain prioritized.
                    Security.removeProvider(BouncyCastleProvider.PROVIDER_NAME)
                    Security.addProvider(BouncyCastleProvider())
                }
            }
        }
    }
}

class SshScriptException(
    override val message: String,
    val rawOutput: String,
    val exitCode: Int,
) : Exception(message)

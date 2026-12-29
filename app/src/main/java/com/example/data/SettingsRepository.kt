package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ConnectionSettings
import com.example.model.ServerProfile
import com.example.model.StoredAppConfiguration
import com.example.security.CryptoManager
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "blockpulse_connection_settings",
)

data class ImportedKeyInfo(
    val displayLocation: String,
    val uriString: String,
)

class SettingsRepository(
    private val context: Context,
    private val cryptoManager: CryptoManager = CryptoManager(),
) {

    private val encryptedKeyFile: File
        get() = File(context.filesDir, ENCRYPTED_KEY_FILENAME)

    private val encryptedPassphraseFile: File
        get() = File(context.filesDir, ENCRYPTED_PASSPHRASE_FILENAME)

    val knownHostsFile: File
        get() = File(context.filesDir, KNOWN_HOSTS_FILENAME)

    val configurationFlow: Flow<StoredAppConfiguration> = context.settingsDataStore.data.map { prefs ->
        val servers = readServersList(prefs)
        val selectedId = prefs[KEY_SELECTED_SERVER_ID].orEmpty()
        val activeServer = servers.firstOrNull { it.id == selectedId } ?: servers.firstOrNull()

        val activeSettings = ConnectionSettings(
            serverId = activeServer?.id.orEmpty(),
            serverName = activeServer?.name.orEmpty(),
            serverIp = activeServer?.serverIp ?: prefs[KEY_SERVER_IP].orEmpty(),
            port = activeServer?.port ?: (prefs[KEY_SSH_PORT] ?: ConnectionSettings.DEFAULT_SSH_PORT),
            username = activeServer?.username ?: prefs[KEY_USERNAME].orEmpty(),
            keyLocation = prefs[KEY_LOCATION].orEmpty(),
            keyUri = prefs[KEY_URI].orEmpty(),
            hasStoredKey = prefs[KEY_HAS_STORED_KEY] == true && encryptedKeyFile.exists(),
            scriptPath = prefs[KEY_SCRIPT_PATH].orEmpty(),
            scriptName = prefs[KEY_SCRIPT_NAME].orEmpty(),
            trustedHostFingerprint = activeServer?.trustedHostFingerprint
                ?.ifBlank { prefs[KEY_TRUSTED_HOST_FINGERPRINT].orEmpty() }
                ?: prefs[KEY_TRUSTED_HOST_FINGERPRINT].orEmpty(),
        )
        StoredAppConfiguration(
            activeSettings = activeSettings,
            servers = servers,
        )
    }

    val settingsFlow: Flow<ConnectionSettings> = configurationFlow.map { it.activeSettings }

    suspend fun getCurrentSettings(): ConnectionSettings = settingsFlow.first()

    /**
     * Saves the active Server & Account profile into the persisted multi-server list
     * alongside the shared Local Private Key and Remote Script settings.
     */
    suspend fun saveSettings(
        settings: ConnectionSettings,
        passphrase: String?,
    ): ServerProfile? = withContext(Dispatchers.IO) {
        var savedProfile: ServerProfile? = null

        context.settingsDataStore.edit { prefs ->
            val currentServers = readServersList(prefs).toMutableList()
            val trimmedIp = settings.serverIp.trim()
            val trimmedUser = settings.username.trim()
            val trimmedName = settings.serverName.trim()

            if (trimmedIp.isNotEmpty() || trimmedUser.isNotEmpty() || trimmedName.isNotEmpty()) {
                val targetId = settings.serverId.ifBlank { UUID.randomUUID().toString() }
                val existingIndex = currentServers.indexOfFirst { it.id == targetId }
                val resolvedName = trimmedName.ifEmpty {
                    trimmedIp.ifEmpty { "Minecraft Server" }
                }
                val existingFingerprint = if (existingIndex >= 0) {
                    val prev = currentServers[existingIndex]
                    if (prev.serverIp == trimmedIp && prev.port == settings.port) {
                        prev.trustedHostFingerprint
                    } else {
                        ""
                    }
                } else {
                    ""
                }

                val profile = ServerProfile(
                    id = targetId,
                    name = resolvedName,
                    serverIp = trimmedIp,
                    port = settings.port,
                    username = trimmedUser,
                    trustedHostFingerprint = settings.trustedHostFingerprint.ifBlank { existingFingerprint },
                )

                if (existingIndex >= 0) {
                    currentServers[existingIndex] = profile
                } else {
                    currentServers.add(profile)
                }

                prefs[KEY_SERVERS_JSON] = serializeServers(currentServers)
                prefs[KEY_SELECTED_SERVER_ID] = profile.id
                prefs[KEY_TRUSTED_HOST_FINGERPRINT] = profile.trustedHostFingerprint
                savedProfile = profile
            }

            prefs[KEY_SERVER_IP] = trimmedIp
            prefs[KEY_SSH_PORT] = settings.port
            prefs[KEY_USERNAME] = trimmedUser
            prefs[KEY_LOCATION] = settings.keyLocation.trim()
            prefs[KEY_URI] = settings.keyUri
            prefs[KEY_HAS_STORED_KEY] = encryptedKeyFile.exists()
            prefs[KEY_SCRIPT_PATH] = settings.scriptPath.trim()
            prefs[KEY_SCRIPT_NAME] = settings.scriptName.trim()
        }

        if (passphrase != null) {
            savePassphrase(passphrase)
        }

        savedProfile
    }

    suspend fun selectServer(serverId: String) = withContext(Dispatchers.IO) {
        context.settingsDataStore.edit { prefs ->
            val servers = readServersList(prefs)
            val chosen = servers.firstOrNull { it.id == serverId } ?: return@edit
            prefs[KEY_SELECTED_SERVER_ID] = chosen.id
            prefs[KEY_SERVER_IP] = chosen.serverIp
            prefs[KEY_SSH_PORT] = chosen.port
            prefs[KEY_USERNAME] = chosen.username
            prefs[KEY_TRUSTED_HOST_FINGERPRINT] = chosen.trustedHostFingerprint
        }
    }

    suspend fun deleteServer(serverId: String) = withContext(Dispatchers.IO) {
        context.settingsDataStore.edit { prefs ->
            val updated = readServersList(prefs).filterNot { it.id == serverId }
            prefs[KEY_SERVERS_JSON] = serializeServers(updated)

            val nextSelected = updated.firstOrNull()
            if (nextSelected != null) {
                prefs[KEY_SELECTED_SERVER_ID] = nextSelected.id
                prefs[KEY_SERVER_IP] = nextSelected.serverIp
                prefs[KEY_SSH_PORT] = nextSelected.port
                prefs[KEY_USERNAME] = nextSelected.username
                prefs[KEY_TRUSTED_HOST_FINGERPRINT] = nextSelected.trustedHostFingerprint
            } else {
                prefs[KEY_SELECTED_SERVER_ID] = ""
                prefs[KEY_SERVER_IP] = ""
                prefs[KEY_SSH_PORT] = ConnectionSettings.DEFAULT_SSH_PORT
                prefs[KEY_USERNAME] = ""
                prefs[KEY_TRUSTED_HOST_FINGERPRINT] = ""
            }
        }
    }

    suspend fun savePassphrase(passphrase: String) = withContext(Dispatchers.IO) {
        if (passphrase.isEmpty()) {
            if (encryptedPassphraseFile.exists()) {
                encryptedPassphraseFile.delete()
            }
            return@withContext
        }
        val plainBytes = passphrase.toByteArray(Charsets.UTF_8)
        try {
            val encrypted = cryptoManager.encrypt(plainBytes)
            encryptedPassphraseFile.writeBytes(encrypted)
        } finally {
            plainBytes.fill(0)
        }
    }

    suspend fun loadPassphrase(): String = withContext(Dispatchers.IO) {
        if (!encryptedPassphraseFile.exists()) return@withContext ""
        return@withContext runCatching {
            val decrypted = cryptoManager.decrypt(encryptedPassphraseFile.readBytes())
            try {
                decrypted.toString(Charsets.UTF_8)
            } finally {
                decrypted.fill(0)
            }
        }.getOrDefault("")
    }

    suspend fun importKeyFromUri(uri: Uri): Result<ImportedKeyInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val rawBytes = readBoundedBytes(uri)
            try {
                validatePrivateKeyFormat(rawBytes)
                val encrypted = cryptoManager.encrypt(rawBytes)
                encryptedKeyFile.writeBytes(encrypted)
            } finally {
                rawBytes.fill(0)
            }

            val displayLocation = resolveDisplayLocation(uri)
            context.settingsDataStore.edit { prefs ->
                prefs[KEY_LOCATION] = displayLocation
                prefs[KEY_URI] = uri.toString()
                prefs[KEY_HAS_STORED_KEY] = true
            }
            ImportedKeyInfo(
                displayLocation = displayLocation,
                uriString = uri.toString(),
            )
        }
    }

    suspend fun importKeyFromText(
        keyText: String,
        label: String,
    ): Result<ImportedKeyInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = keyText.trim()
            if (normalized.isEmpty()) {
                throw IllegalArgumentException("Paste your OpenSSH or PEM private key text first.")
            }
            val rawBytes = (normalized + "\n").toByteArray(Charsets.UTF_8)
            if (rawBytes.size > MAX_KEY_SIZE_BYTES) {
                rawBytes.fill(0)
                throw IllegalArgumentException("Key text exceeds maximum supported size (64 KB).")
            }
            try {
                validatePrivateKeyFormat(rawBytes)
                val encrypted = cryptoManager.encrypt(rawBytes)
                encryptedKeyFile.writeBytes(encrypted)
            } finally {
                rawBytes.fill(0)
            }

            val displayLocation = label.trim().ifEmpty { "id_ed25519 (pasted)" }
            context.settingsDataStore.edit { prefs ->
                prefs[KEY_LOCATION] = displayLocation
                prefs[KEY_URI] = ""
                prefs[KEY_HAS_STORED_KEY] = true
            }
            ImportedKeyInfo(
                displayLocation = displayLocation,
                uriString = "",
            )
        }
    }

    suspend fun clearImportedKey() = withContext(Dispatchers.IO) {
        if (encryptedKeyFile.exists()) {
            encryptedKeyFile.delete()
        }
        if (encryptedPassphraseFile.exists()) {
            encryptedPassphraseFile.delete()
        }
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_LOCATION] = ""
            prefs[KEY_URI] = ""
            prefs[KEY_HAS_STORED_KEY] = false
        }
    }

    suspend fun resolvePrivateKeyBytes(settings: ConnectionSettings): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            if (encryptedKeyFile.exists() && settings.hasStoredKey) {
                return@withContext runCatching {
                    cryptoManager.decrypt(encryptedKeyFile.readBytes())
                }.recoverCatching {
                    throw IllegalStateException(
                        "Stored SSH key could not be decrypted. Please re-select your key file.",
                    )
                }
            }

            val manualPath = settings.keyLocation.trim()
            if (manualPath.isNotEmpty() && !manualPath.startsWith("content://")) {
                val file = File(manualPath)
                if (file.exists() && file.isFile && file.canRead()) {
                    if (file.length() > MAX_KEY_SIZE_BYTES) {
                        return@withContext Result.failure(
                            IllegalArgumentException("Key file exceeds maximum supported size (64 KB)."),
                        )
                    }
                    val bytes = file.readBytes()
                    return@withContext runCatching {
                        validatePrivateKeyFormat(bytes)
                        bytes
                    }
                }
                return@withContext Result.failure(
                    IllegalStateException(
                        "Cannot read key at '$manualPath'. Tap 'Browse Key' to import it securely.",
                    ),
                )
            }

            Result.failure(
                IllegalStateException("No SSH private key selected. Tap 'Browse Key' in Settings."),
            )
        }

    suspend fun updateTrustedHostFingerprint(
        fingerprint: String,
        host: String = "",
        port: Int = ConnectionSettings.DEFAULT_SSH_PORT,
    ) = withContext(Dispatchers.IO) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_TRUSTED_HOST_FINGERPRINT] = fingerprint
            val servers = readServersList(prefs)
            if (servers.isNotEmpty()) {
                val selectedId = prefs[KEY_SELECTED_SERVER_ID].orEmpty()
                val updated = servers.map { server ->
                    val matchesEndpoint = host.isNotBlank() &&
                        server.serverIp.equals(host.trim(), ignoreCase = true) &&
                        server.port == port
                    val matchesSelected = host.isBlank() && server.id == selectedId
                    if (matchesEndpoint || matchesSelected) {
                        server.copy(trustedHostFingerprint = fingerprint)
                    } else {
                        server
                    }
                }
                prefs[KEY_SERVERS_JSON] = serializeServers(updated)
            }
        }
    }

    suspend fun clearKnownHosts() = withContext(Dispatchers.IO) {
        if (knownHostsFile.exists()) {
            knownHostsFile.delete()
        }
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_TRUSTED_HOST_FINGERPRINT] = ""
            val servers = readServersList(prefs)
            if (servers.isNotEmpty()) {
                prefs[KEY_SERVERS_JSON] = serializeServers(
                    servers.map { it.copy(trustedHostFingerprint = "") },
                )
            }
        }
    }

    private fun readServersList(prefs: Preferences): List<ServerProfile> {
        val rawJson = prefs[KEY_SERVERS_JSON]
        if (!rawJson.isNullOrBlank()) {
            return parseServers(rawJson)
        }
        // Seamless one-time migration for existing single-server installations
        val legacyIp = prefs[KEY_SERVER_IP].orEmpty().trim()
        val legacyUser = prefs[KEY_USERNAME].orEmpty().trim()
        if (legacyIp.isNotEmpty() || legacyUser.isNotEmpty()) {
            return listOf(
                ServerProfile(
                    id = LEGACY_DEFAULT_SERVER_ID,
                    name = "Minecraft Server",
                    serverIp = legacyIp,
                    port = prefs[KEY_SSH_PORT] ?: ConnectionSettings.DEFAULT_SSH_PORT,
                    username = legacyUser,
                    trustedHostFingerprint = prefs[KEY_TRUSTED_HOST_FINGERPRINT].orEmpty(),
                ),
            )
        }
        return emptyList()
    }

    private fun readBoundedBytes(uri: Uri): ByteArray {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Unable to open the selected key file.")
        stream.use { input ->
            val buffer = ByteArray(4096)
            val output = ByteArrayOutputStream()
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_KEY_SIZE_BYTES) {
                    throw IllegalArgumentException(
                        "Selected file is larger than 64 KB and does not look like an SSH private key.",
                    )
                }
                output.write(buffer, 0, read)
            }
            if (total == 0) {
                throw IllegalArgumentException("Selected key file is empty.")
            }
            return output.toByteArray()
        }
    }

    private fun validatePrivateKeyFormat(bytes: ByteArray) {
        val preview = bytes.decodeToString(throwOnInvalidSequence = false)
        if (preview.contains("PuTTY-User-Key-File", ignoreCase = true)) {
            throw IllegalArgumentException(
                "PuTTY (.ppk) keys must be converted to OpenSSH/PEM format before importing.",
            )
        }
        val hasValidHeader = preview.contains("PRIVATE KEY", ignoreCase = true) ||
            preview.contains("BEGIN OPENSSH", ignoreCase = true)
        if (!hasValidHeader) {
            throw IllegalArgumentException(
                "File does not appear to be an OpenSSH or PEM private key (missing 'BEGIN ... PRIVATE KEY' header).",
            )
        }
    }

    private fun resolveDisplayLocation(uri: Uri): String {
        var displayName: String? = null
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        displayName = cursor.getString(idx)
                    }
                }
            }
        }
        if (!displayName.isNullOrBlank()) {
            return displayName!!
        }
        return uri.lastPathSegment?.substringAfterLast('/')?.ifBlank { uri.toString() }
            ?: uri.toString()
    }

    companion object {
        private const val MAX_KEY_SIZE_BYTES = 64 * 1024
        private const val ENCRYPTED_KEY_FILENAME = "ssh_private_key.enc"
        private const val ENCRYPTED_PASSPHRASE_FILENAME = "ssh_passphrase.enc"
        private const val KNOWN_HOSTS_FILENAME = "known_hosts"
        private const val LEGACY_DEFAULT_SERVER_ID = "default_server"

        private val KEY_SERVERS_JSON = stringPreferencesKey("saved_servers_json")
        private val KEY_SELECTED_SERVER_ID = stringPreferencesKey("selected_server_id")
        private val KEY_SERVER_IP = stringPreferencesKey("server_ip")
        private val KEY_SSH_PORT = intPreferencesKey("ssh_port")
        private val KEY_USERNAME = stringPreferencesKey("username")
        private val KEY_LOCATION = stringPreferencesKey("key_location")
        private val KEY_URI = stringPreferencesKey("key_uri")
        private val KEY_HAS_STORED_KEY = booleanPreferencesKey("has_stored_key")
        private val KEY_SCRIPT_PATH = stringPreferencesKey("script_path")
        private val KEY_SCRIPT_NAME = stringPreferencesKey("script_name")
        private val KEY_TRUSTED_HOST_FINGERPRINT = stringPreferencesKey("trusted_host_fingerprint")

        internal fun serializeServers(servers: List<ServerProfile>): String {
            val array = JSONArray()
            servers.forEach { server ->
                array.put(
                    JSONObject().apply {
                        put("id", server.id)
                        put("name", server.name)
                        put("serverIp", server.serverIp)
                        put("port", server.port)
                        put("username", server.username)
                        put("trustedHostFingerprint", server.trustedHostFingerprint)
                    },
                )
            }
            return array.toString()
        }

        internal fun parseServers(json: String): List<ServerProfile> {
            return runCatching {
                val array = JSONArray(json)
                buildList {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val id = obj.optString("id").trim()
                        if (id.isEmpty()) continue
                        add(
                            ServerProfile(
                                id = id,
                                name = obj.optString("name"),
                                serverIp = obj.optString("serverIp"),
                                port = obj.optInt("port", ConnectionSettings.DEFAULT_SSH_PORT)
                                    .coerceIn(1, 65535),
                                username = obj.optString("username"),
                                trustedHostFingerprint = obj.optString("trustedHostFingerprint"),
                            ),
                        )
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
}

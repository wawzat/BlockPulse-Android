package com.example.model

data class ServerProfile(
    val id: String,
    val name: String,
    val serverIp: String,
    val port: Int = ConnectionSettings.DEFAULT_SSH_PORT,
    val username: String,
    val trustedHostFingerprint: String = "",
) {
    val displayLabel: String
        get() = name.trim().ifEmpty { serverIp.trim().ifEmpty { "Unnamed Server" } }

    val endpointSummary: String
        get() = buildString {
            if (username.isNotBlank()) {
                append(username.trim())
                append("@")
            }
            append(serverIp.trim())
            append(":")
            append(port)
        }
}

data class ConnectionSettings(
    val serverId: String = "",
    val serverName: String = "",
    val serverIp: String = "",
    val port: Int = DEFAULT_SSH_PORT,
    val username: String = "",
    val keyLocation: String = "",
    val keyUri: String = "",
    val hasStoredKey: Boolean = false,
    val scriptPath: String = "",
    val scriptName: String = "",
    val trustedHostFingerprint: String = "",
) {
    val isReadyForConnection: Boolean
        get() = serverIp.isNotBlank() &&
            username.isNotBlank() &&
            port in 1..65535 &&
            (hasStoredKey || keyLocation.isNotBlank())

    val isReadyForScript: Boolean
        get() = isReadyForConnection && scriptName.isNotBlank()

    companion object {
        const val DEFAULT_SSH_PORT = 22
    }
}

data class StoredAppConfiguration(
    val activeSettings: ConnectionSettings = ConnectionSettings(),
    val servers: List<ServerProfile> = emptyList(),
)

data class PlayerParseResult(
    val players: List<String>,
    val onlineCount: Int,
    val maxPlayers: Int?,
    val summary: String,
    val isServerRunning: Boolean = true,
    val matchedKnownFormat: Boolean = false,
)

data class ServerQueryResult(
    val players: List<String>,
    val onlineCount: Int,
    val maxPlayers: Int?,
    val summary: String,
    val rawStdout: String,
    val rawStderr: String,
    val exitCode: Int,
    val latencyMs: Long,
    val timestampMillis: Long,
    val hostFingerprint: String?,
    val isServerRunning: Boolean = true,
)

sealed interface ServerQueryState {
    data object Idle : ServerQueryState
    data object Loading : ServerQueryState
    data class Success(val result: ServerQueryResult) : ServerQueryState
    data class Error(
        val message: String,
        val rawOutput: String = "",
        val exitCode: Int? = null,
    ) : ServerQueryState
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(
        val message: String,
        val latencyMs: Long,
        val hostFingerprint: String?,
    ) : ConnectionTestState
    data class Failure(val message: String) : ConnectionTestState
}

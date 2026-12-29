package com.example.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SettingsRepository
import com.example.model.ConnectionSettings
import com.example.model.ConnectionTestState
import com.example.model.ServerProfile
import com.example.model.ServerQueryState
import com.example.ssh.CommandSanitizer
import com.example.ssh.SshClient
import com.example.ssh.SshScriptException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SettingsFormState(
    val serverId: String = "",
    val serverName: String = "",
    val serverIp: String = "",
    val portText: String = ConnectionSettings.DEFAULT_SSH_PORT.toString(),
    val username: String = "",
    val keyLocation: String = "",
    val keyUri: String = "",
    val hasStoredKey: Boolean = false,
    val passphrase: String = "",
    val scriptPath: String = "",
    val scriptName: String = "",
    val trustedHostFingerprint: String = "",
    val isCreatingNewServer: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val validationError: String? = null,
) {
    fun toConnectionSettings(): ConnectionSettings {
        val parsedPort = portText.trim().toIntOrNull() ?: ConnectionSettings.DEFAULT_SSH_PORT
        return ConnectionSettings(
            serverId = if (isCreatingNewServer) "" else serverId,
            serverName = serverName.trim(),
            serverIp = serverIp.trim(),
            port = parsedPort,
            username = username.trim(),
            keyLocation = keyLocation.trim(),
            keyUri = keyUri,
            hasStoredKey = hasStoredKey,
            scriptPath = scriptPath.trim(),
            scriptName = scriptName.trim(),
            trustedHostFingerprint = trustedHostFingerprint,
        )
    }
}

data class BlockPulseUiState(
    val savedSettings: ConnectionSettings = ConnectionSettings(),
    val savedServers: List<ServerProfile> = emptyList(),
    val form: SettingsFormState = SettingsFormState(),
    val queryState: ServerQueryState = ServerQueryState.Idle,
    val testState: ConnectionTestState = ConnectionTestState.Idle,
    val isInitialized: Boolean = false,
)

class BlockPulseViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application.applicationContext)
    private val sshClient = SshClient(settingsRepository)

    private val _uiState = MutableStateFlow(BlockPulseUiState())
    val uiState: StateFlow<BlockPulseUiState> = _uiState.asStateFlow()

    private val _toastEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastEvents: SharedFlow<String> = _toastEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            val savedPassphrase = settingsRepository.loadPassphrase()
            settingsRepository.configurationFlow.collect { config ->
                val saved = config.activeSettings
                _uiState.update { current ->
                    val shouldSyncForm = !current.isInitialized ||
                        (!current.form.hasUnsavedChanges && !current.form.isCreatingNewServer)
                    val nextForm = if (shouldSyncForm) {
                        SettingsFormState(
                            serverId = saved.serverId,
                            serverName = saved.serverName,
                            serverIp = saved.serverIp,
                            portText = saved.port.toString(),
                            username = saved.username,
                            keyLocation = saved.keyLocation,
                            keyUri = saved.keyUri,
                            hasStoredKey = saved.hasStoredKey,
                            passphrase = if (!current.isInitialized) savedPassphrase else current.form.passphrase,
                            scriptPath = saved.scriptPath,
                            scriptName = saved.scriptName,
                            trustedHostFingerprint = saved.trustedHostFingerprint,
                            isCreatingNewServer = false,
                            hasUnsavedChanges = false,
                            validationError = null,
                        )
                    } else {
                        current.form.copy(
                            hasStoredKey = saved.hasStoredKey,
                            trustedHostFingerprint = if (current.form.serverId == saved.serverId) {
                                saved.trustedHostFingerprint
                            } else {
                                current.form.trustedHostFingerprint
                            },
                        )
                    }
                    current.copy(
                        savedSettings = saved,
                        savedServers = config.servers,
                        form = nextForm,
                        isInitialized = true,
                    )
                }
            }
        }
    }

    fun onServerNameChange(value: String) {
        updateForm { copy(serverName = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onServerIpChange(value: String) {
        updateForm { copy(serverIp = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onPortChange(value: String) {
        val digitsOnly = value.filter { it.isDigit() }.take(5)
        updateForm { copy(portText = digitsOnly, hasUnsavedChanges = true, validationError = null) }
    }

    fun onUsernameChange(value: String) {
        updateForm { copy(username = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onKeyLocationChange(value: String) {
        updateForm { copy(keyLocation = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onPassphraseChange(value: String) {
        updateForm { copy(passphrase = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onScriptPathChange(value: String) {
        updateForm { copy(scriptPath = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onScriptNameChange(value: String) {
        updateForm { copy(scriptName = value, hasUnsavedChanges = true, validationError = null) }
    }

    fun onSelectServer(serverId: String) {
        val chosen = _uiState.value.savedServers.firstOrNull { it.id == serverId } ?: return
        val serverChanged = _uiState.value.savedSettings.serverId != chosen.id

        _uiState.update { current ->
            current.copy(
                form = current.form.copy(
                    serverId = chosen.id,
                    serverName = chosen.name,
                    serverIp = chosen.serverIp,
                    portText = chosen.port.toString(),
                    username = chosen.username,
                    trustedHostFingerprint = chosen.trustedHostFingerprint,
                    isCreatingNewServer = false,
                    hasUnsavedChanges = false,
                    validationError = null,
                ),
                queryState = if (serverChanged) ServerQueryState.Idle else current.queryState,
                testState = ConnectionTestState.Idle,
            )
        }

        viewModelScope.launch {
            settingsRepository.selectServer(serverId)
        }
    }

    fun onStartNewServer() {
        _uiState.update { current ->
            current.copy(
                form = current.form.copy(
                    serverId = "",
                    serverName = "",
                    serverIp = "",
                    portText = ConnectionSettings.DEFAULT_SSH_PORT.toString(),
                    username = "",
                    trustedHostFingerprint = "",
                    isCreatingNewServer = true,
                    hasUnsavedChanges = true,
                    validationError = null,
                ),
                testState = ConnectionTestState.Idle,
            )
        }
    }

    fun onDeleteSelectedServer() {
        val targetId = _uiState.value.form.serverId
        if (targetId.isBlank() || _uiState.value.form.isCreatingNewServer) {
            // Cancel adding a new server and restore active saved server if any
            val saved = _uiState.value.savedSettings
            updateForm {
                copy(
                    serverId = saved.serverId,
                    serverName = saved.serverName,
                    serverIp = saved.serverIp,
                    portText = saved.port.toString(),
                    username = saved.username,
                    trustedHostFingerprint = saved.trustedHostFingerprint,
                    isCreatingNewServer = false,
                    hasUnsavedChanges = false,
                    validationError = null,
                )
            }
            return
        }

        val deletedName = _uiState.value.savedServers
            .firstOrNull { it.id == targetId }
            ?.displayLabel
            ?: "Server"

        viewModelScope.launch {
            settingsRepository.deleteServer(targetId)
            _uiState.update { current ->
                current.copy(
                    form = current.form.copy(
                        isCreatingNewServer = false,
                        hasUnsavedChanges = false,
                        validationError = null,
                    ),
                    queryState = ServerQueryState.Idle,
                    testState = ConnectionTestState.Idle,
                )
            }
            emitToast("Removed server: $deletedName")
        }
    }

    fun importPrivateKey(uri: Uri) {
        viewModelScope.launch {
            settingsRepository.importKeyFromUri(uri).fold(
                onSuccess = { info ->
                    updateForm {
                        copy(
                            keyLocation = info.displayLocation,
                            keyUri = info.uriString,
                            hasStoredKey = true,
                            validationError = null,
                        )
                    }
                    _uiState.update { it.copy(testState = ConnectionTestState.Idle) }
                    emitToast("SSH key imported securely: ${info.displayLocation}")
                },
                onFailure = { error ->
                    val message = error.message ?: "Failed to import SSH key file."
                    updateForm { copy(validationError = message) }
                    emitToast(message)
                },
            )
        }
    }

    fun importPrivateKeyText(keyText: String, label: String) {
        viewModelScope.launch {
            settingsRepository.importKeyFromText(keyText = keyText, label = label).fold(
                onSuccess = { info ->
                    updateForm {
                        copy(
                            keyLocation = info.displayLocation,
                            keyUri = info.uriString,
                            hasStoredKey = true,
                            validationError = null,
                        )
                    }
                    _uiState.update { it.copy(testState = ConnectionTestState.Idle) }
                    emitToast("SSH key imported securely: ${info.displayLocation}")
                },
                onFailure = { error ->
                    val message = error.message ?: "Failed to import pasted SSH key."
                    updateForm { copy(validationError = message) }
                    emitToast(message)
                },
            )
        }
    }

    fun clearPrivateKey() {
        viewModelScope.launch {
            settingsRepository.clearImportedKey()
            updateForm {
                copy(
                    keyLocation = "",
                    keyUri = "",
                    hasStoredKey = false,
                    passphrase = "",
                    validationError = null,
                )
            }
            _uiState.update { it.copy(testState = ConnectionTestState.Idle) }
            emitToast("Local SSH key removed")
        }
    }

    fun saveSettings() {
        val form = _uiState.value.form
        val validationFailure = validateFormForSave(form)
        if (validationFailure != null) {
            updateForm { copy(validationError = validationFailure) }
            emitToast(validationFailure)
            return
        }

        viewModelScope.launch {
            val previousServerId = _uiState.value.savedSettings.serverId
            val settingsToSave = form.toConnectionSettings()
            val savedProfile = settingsRepository.saveSettings(
                settings = settingsToSave,
                passphrase = form.passphrase,
            )
            _uiState.update { current ->
                val switchedServer = savedProfile != null && savedProfile.id != previousServerId
                current.copy(
                    form = current.form.copy(
                        serverId = savedProfile?.id ?: current.form.serverId,
                        serverName = savedProfile?.name ?: current.form.serverName,
                        isCreatingNewServer = false,
                        hasUnsavedChanges = false,
                        validationError = null,
                    ),
                    queryState = if (switchedServer) ServerQueryState.Idle else current.queryState,
                )
            }
            val label = savedProfile?.displayLabel
            emitToast(
                if (!label.isNullOrBlank()) "Saved settings for $label" else "Connection settings saved",
            )
        }
    }

    fun testConnection() {
        val form = _uiState.value.form
        val validationFailure = validateFormForHandshake(form)
        if (validationFailure != null) {
            updateForm { copy(validationError = validationFailure) }
            _uiState.update { it.copy(testState = ConnectionTestState.Failure(validationFailure)) }
            emitToast("Connection failed: $validationFailure")
            return
        }

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    testState = ConnectionTestState.Testing,
                    form = it.form.copy(validationError = null),
                )
            }

            val draftSettings = form.toConnectionSettings()
            val outcome = sshClient.testConnection(
                settings = draftSettings,
                passphrase = form.passphrase,
            )

            if (outcome.success) {
                _uiState.update {
                    it.copy(
                        testState = ConnectionTestState.Success(
                            message = outcome.message,
                            latencyMs = outcome.latencyMs,
                            hostFingerprint = outcome.hostFingerprint,
                        ),
                    )
                }
                emitToast("Connection successful! (${outcome.latencyMs} ms)")
            } else {
                _uiState.update {
                    it.copy(testState = ConnectionTestState.Failure(outcome.message))
                }
                emitToast("Connection failed: ${outcome.message}")
            }
        }
    }

    fun checkOnlinePlayers() {
        val settings = _uiState.value.savedSettings
        if (!settings.isReadyForScript) {
            val message = "Complete server IP, username, private key, and script name in Settings first."
            _uiState.update { it.copy(queryState = ServerQueryState.Error(message)) }
            emitToast(message)
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(queryState = ServerQueryState.Loading) }
            val passphrase = settingsRepository.loadPassphrase()
            val result = sshClient.runPlayerScript(
                settings = settings,
                passphrase = passphrase,
            )

            result.fold(
                onSuccess = { queryResult ->
                    _uiState.update { it.copy(queryState = ServerQueryState.Success(queryResult)) }
                },
                onFailure = { error ->
                    val friendly = sshClient.formatFriendlyError(error)
                    val scriptEx = error as? SshScriptException
                    _uiState.update {
                        it.copy(
                            queryState = ServerQueryState.Error(
                                message = friendly,
                                rawOutput = scriptEx?.rawOutput.orEmpty(),
                                exitCode = scriptEx?.exitCode,
                            ),
                        )
                    }
                    emitToast(friendly)
                },
            )
        }
    }

    fun forgetTrustedHostKey() {
        viewModelScope.launch {
            settingsRepository.clearKnownHosts()
            emitToast("Trusted SSH host key cleared")
        }
    }

    private fun validateFormForHandshake(form: SettingsFormState): String? {
        CommandSanitizer.validateHost(form.serverIp).onFailure { return it.message }
        val port = form.portText.trim().toIntOrNull()
            ?: return "SSH port must be a valid number (1–65535)."
        CommandSanitizer.validatePort(port).onFailure { return it.message }
        CommandSanitizer.validateUsername(form.username).onFailure { return it.message }
        if (!form.hasStoredKey && form.keyLocation.isBlank()) {
            return "Select a local SSH private key first."
        }
        return null
    }

    private fun validateFormForSave(form: SettingsFormState): String? {
        val hasServerInput = form.isCreatingNewServer ||
            form.serverName.isNotBlank() ||
            form.serverIp.isNotBlank() ||
            form.username.isNotBlank()

        if (hasServerInput) {
            if (form.serverIp.isBlank()) {
                return "Server IP address or hostname is required."
            }
            CommandSanitizer.validateHost(form.serverIp).onFailure { return it.message }
            if (form.username.isBlank()) {
                return "SSH username is required."
            }
            CommandSanitizer.validateUsername(form.username).onFailure { return it.message }
        }

        val port = form.portText.trim().toIntOrNull()
            ?: return "SSH port must be a valid number (1–65535)."
        CommandSanitizer.validatePort(port).onFailure { return it.message }

        if (form.scriptPath.isNotBlank()) {
            CommandSanitizer.validateScriptPath(form.scriptPath).onFailure { return it.message }
        }
        if (form.scriptName.isNotBlank()) {
            CommandSanitizer.validateScriptName(form.scriptName).onFailure { return it.message }
        }
        return null
    }

    private fun updateForm(transform: SettingsFormState.() -> SettingsFormState) {
        _uiState.update { current ->
            current.copy(form = current.form.transform())
        }
    }

    private fun emitToast(message: String) {
        _toastEvents.tryEmit(message)
    }
}

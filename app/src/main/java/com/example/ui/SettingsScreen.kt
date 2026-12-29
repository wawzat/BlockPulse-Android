package com.example.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.ConnectionTestState
import com.example.model.ServerProfile
import com.example.ssh.CommandSanitizer
import com.example.ui.theme.TerminalTextStyle

@Composable
fun SettingsScreen(
    form: SettingsFormState,
    savedServers: List<ServerProfile>,
    testState: ConnectionTestState,
    onSelectServer: (String) -> Unit,
    onAddNewServer: () -> Unit,
    onDeleteSelectedServer: () -> Unit,
    onServerNameChange: (String) -> Unit,
    onServerIpChange: (String) -> Unit,
    onPortChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onKeyLocationChange: (String) -> Unit,
    onPassphraseChange: (String) -> Unit,
    onScriptPathChange: (String) -> Unit,
    onScriptNameChange: (String) -> Unit,
    onImportKeyUri: (android.net.Uri) -> Unit,
    onImportKeyText: (String, String) -> Unit,
    onClearKey: () -> Unit,
    onTestConnection: () -> Unit,
    onSaveSettings: () -> Unit,
    onForgetTrustedHost: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showPassphrase by rememberSaveable { mutableStateOf(false) }
    var showPasteKeyDialog by rememberSaveable { mutableStateOf(false) }

    // Zero-permission SAF picker opened directly at Internal Storage > Documents with advanced storage visible
    val keyPickerContract = remember { OpenKeyDocumentContract() }
    val keyPickerLauncher = rememberLauncherForActivityResult(
        contract = keyPickerContract,
    ) { uri ->
        if (uri != null) {
            onImportKeyUri(uri)
        }
    }

    if (showPasteKeyDialog) {
        PasteKeyDialog(
            initialLabel = form.keyLocation.ifBlank { "id_ed25519" },
            onDismiss = { showPasteKeyDialog = false },
            onConfirm = { keyText, label ->
                showPasteKeyDialog = false
                onImportKeyText(keyText, label)
            },
        )
    }

    val commandPreview = remember(form.scriptPath, form.scriptName) {
        CommandSanitizer.previewCommand(form.scriptPath, form.scriptName)
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "settings_header") {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = stringResource(R.string.settings_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (form.validationError != null) {
                item(key = "validation_error") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f),
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = form.validationError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                        }
                    }
                }
            }

            // 1. Server & Account
            item(key = "section_server") {
                SettingsSectionCard(
                    title = stringResource(R.string.section_server),
                    icon = Icons.Outlined.Dns,
                ) {
                    if (savedServers.isNotEmpty() || form.isCreatingNewServer) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            ServerProfileDropdown(
                                servers = savedServers,
                                selectedServerId = form.serverId,
                                isCreatingNew = form.isCreatingNewServer,
                                onSelectServer = onSelectServer,
                                onAddNewServer = onAddNewServer,
                                testTagName = "server_selector_dropdown",
                                modifier = Modifier.weight(1f),
                            )

                            if (form.serverId.isNotBlank() || (form.isCreatingNewServer && savedServers.isNotEmpty())) {
                                IconButton(
                                    onClick = onDeleteSelectedServer,
                                    modifier = Modifier.testTag("delete_server_button"),
                                ) {
                                    Icon(
                                        imageVector = if (form.isCreatingNewServer) {
                                            Icons.Filled.Close
                                        } else {
                                            Icons.Filled.DeleteOutline
                                        },
                                        contentDescription = stringResource(R.string.action_delete_server),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = form.serverName,
                        onValueChange = onServerNameChange,
                        label = { Text(stringResource(R.string.label_server_name)) },
                        placeholder = { Text(stringResource(R.string.hint_server_name)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Label,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("server_name_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = form.serverIp,
                            onValueChange = onServerIpChange,
                            label = { Text(stringResource(R.string.label_server_ip)) },
                            placeholder = { Text(stringResource(R.string.hint_server_ip)) },
                            singleLine = true,
                            textStyle = TerminalTextStyle,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Uri,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("server_ip_input"),
                        )

                        OutlinedTextField(
                            value = form.portText,
                            onValueChange = onPortChange,
                            label = { Text(stringResource(R.string.label_ssh_port)) },
                            singleLine = true,
                            textStyle = TerminalTextStyle,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Next,
                            ),
                            modifier = Modifier
                                .width(92.dp)
                                .testTag("ssh_port_input"),
                        )
                    }

                    OutlinedTextField(
                        value = form.username,
                        onValueChange = onUsernameChange,
                        label = { Text(stringResource(R.string.label_username)) },
                        placeholder = { Text(stringResource(R.string.hint_username)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Person,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("username_input"),
                    )
                }
            }

            // 2. Local Private Key
            item(key = "section_key") {
                SettingsSectionCard(
                    title = stringResource(R.string.section_key),
                    icon = Icons.Filled.Key,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KeyStatusPill(hasStoredKey = form.hasStoredKey)

                        if (form.hasStoredKey || form.keyLocation.isNotBlank()) {
                            IconButton(
                                onClick = onClearKey,
                                modifier = Modifier.testTag("clear_key_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = stringResource(R.string.action_clear_key),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = form.keyLocation,
                        onValueChange = onKeyLocationChange,
                        label = { Text(stringResource(R.string.label_key_location)) },
                        placeholder = { Text(stringResource(R.string.hint_key_location)) },
                        singleLine = true,
                        textStyle = TerminalTextStyle,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("key_location_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        FilledTonalButton(
                            onClick = { keyPickerLauncher.launch(arrayOf("*/*")) },
                            shape = MaterialTheme.shapes.medium,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("browse_key_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.FolderOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_browse_key),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        OutlinedButton(
                            onClick = { showPasteKeyDialog = true },
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("paste_key_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_paste_key),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = form.passphrase,
                        onValueChange = onPassphraseChange,
                        label = { Text(stringResource(R.string.label_key_passphrase)) },
                        placeholder = { Text(stringResource(R.string.hint_key_passphrase)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Filled.Lock,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { showPassphrase = !showPassphrase },
                                modifier = Modifier.testTag("toggle_passphrase_visibility"),
                            ) {
                                Icon(
                                    imageVector = if (showPassphrase) {
                                        Icons.Filled.VisibilityOff
                                    } else {
                                        Icons.Filled.Visibility
                                    },
                                    contentDescription = stringResource(R.string.cd_toggle_passphrase),
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        visualTransformation = if (showPassphrase) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("key_passphrase_input"),
                    )
                }
            }

            // 3. Remote Script
            item(key = "section_script") {
                SettingsSectionCard(
                    title = stringResource(R.string.section_script),
                    icon = Icons.Filled.Terminal,
                ) {
                    OutlinedTextField(
                        value = form.scriptPath,
                        onValueChange = onScriptPathChange,
                        label = { Text(stringResource(R.string.label_script_path)) },
                        placeholder = { Text(stringResource(R.string.hint_script_path)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Folder,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        singleLine = true,
                        textStyle = TerminalTextStyle,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("script_path_input"),
                    )

                    OutlinedTextField(
                        value = form.scriptName,
                        onValueChange = onScriptNameChange,
                        label = { Text(stringResource(R.string.label_script_name)) },
                        placeholder = { Text(stringResource(R.string.hint_script_name)) },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Outlined.Description,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        singleLine = true,
                        textStyle = TerminalTextStyle,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("script_name_input"),
                    )

                    Surface(
                        color = MaterialTheme.colorScheme.background,
                        shape = MaterialTheme.shapes.small,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.command_preview_label),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val isInvalid = commandPreview.startsWith("Invalid:")
                            Text(
                                text = "$ $commandPreview",
                                style = TerminalTextStyle,
                                color = if (isInvalid) {
                                    MaterialTheme.colorScheme.error
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                            )
                        }
                    }
                }
            }

            // 4. Test Connection & Save Actions
            item(key = "section_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    val isTesting = testState is ConnectionTestState.Testing

                    OutlinedButton(
                        onClick = onTestConnection,
                        enabled = !isTesting,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.secondary),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("test_connection_button"),
                    ) {
                        if (isTesting) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.action_testing_connection),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Bolt,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.action_test_connection),
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }

                    AnimatedVisibility(visible = testState is ConnectionTestState.Success || testState is ConnectionTestState.Failure) {
                        TestConnectionStatusBanner(testState = testState)
                    }

                    Button(
                        onClick = onSaveSettings,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .testTag("save_settings_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Save,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (form.hasUnsavedChanges) {
                                "${stringResource(R.string.action_save_settings)} *"
                            } else {
                                stringResource(R.string.action_save_settings)
                            },
                        )
                    }
                }
            }

            // 5. Host Verification (TOFU)
            item(key = "section_host_trust") {
                SettingsSectionCard(
                    title = stringResource(R.string.section_host_trust),
                    icon = Icons.Filled.Security,
                ) {
                    val hasFingerprint = form.trustedHostFingerprint.isNotBlank()
                    Text(
                        text = if (hasFingerprint) {
                            "Pinned server host key fingerprint:"
                        } else {
                            "The server's SSH host key will be pinned automatically on your first successful connection."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    if (hasFingerprint) {
                        Surface(
                            color = MaterialTheme.colorScheme.background,
                            shape = MaterialTheme.shapes.small,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = form.trustedHostFingerprint,
                                style = TerminalTextStyle,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(10.dp),
                            )
                        }

                        OutlinedButton(
                            onClick = onForgetTrustedHost,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("reset_host_key_button"),
                        ) {
                            Text(text = stringResource(R.string.action_reset_host_key))
                        }
                    }
                }
            }

            item(key = "settings_bottom_spacer") {
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            content()
        }
    }
}

@Composable
private fun KeyStatusPill(hasStoredKey: Boolean) {
    val containerColor = if (hasStoredKey) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val contentColor = if (hasStoredKey) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = if (hasStoredKey) Icons.Filled.CheckCircle else Icons.Filled.Key,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = if (hasStoredKey) {
                    stringResource(R.string.key_loaded_badge)
                } else {
                    stringResource(R.string.key_missing_badge)
                },
                style = MaterialTheme.typography.labelMedium,
                color = contentColor,
            )
        }
    }
}

@Composable
private fun TestConnectionStatusBanner(testState: ConnectionTestState) {
    when (testState) {
        is ConnectionTestState.Success -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_connection_success_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = testState.message,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                        )
                        if (!testState.hostFingerprint.isNullOrBlank()) {
                            Text(
                                text = testState.hostFingerprint,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
            }
        }

        is ConnectionTestState.Failure -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                shape = MaterialTheme.shapes.medium,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("test_connection_error_banner"),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = testState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }
        }

        else -> Unit
    }
}

/**
 * Custom OpenDocument contract that hints Android's system file picker to open directly in
 * Internal storage > Documents and expose internal storage in the navigation drawer.
 */
private class OpenKeyDocumentContract : ActivityResultContracts.OpenDocument() {
    override fun createIntent(context: Context, input: Array<String>): Intent {
        return super.createIntent(context, input).apply {
            putExtra("android.content.extra.SHOW_ADVANCED", true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val documentsUri = DocumentsContract.buildDocumentUri(
                    "com.android.externalstorage.documents",
                    "primary:Documents",
                )
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, documentsUri)
            }
        }
    }
}

@Composable
private fun PasteKeyDialog(
    initialLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (keyText: String, label: String) -> Unit,
) {
    var label by rememberSaveable { mutableStateOf(initialLabel) }
    var keyText by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = stringResource(R.string.paste_key_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text(stringResource(R.string.paste_key_label_hint)) },
                    singleLine = true,
                    textStyle = TerminalTextStyle,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_key_label_input"),
                )
                OutlinedTextField(
                    value = keyText,
                    onValueChange = { keyText = it },
                    placeholder = { Text(stringResource(R.string.paste_key_dialog_hint)) },
                    textStyle = TerminalTextStyle,
                    minLines = 5,
                    maxLines = 8,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("paste_key_text_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(keyText, label) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("confirm_paste_key_button"),
            ) {
                Text(text = stringResource(R.string.action_import_key))
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("cancel_paste_key_button"),
            ) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}


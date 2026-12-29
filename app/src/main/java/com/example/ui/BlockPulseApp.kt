package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R

private enum class AppDestination {
    DASHBOARD,
    SETTINGS,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BlockPulseApp(
    viewModel: BlockPulseViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var currentDestination by rememberSaveable { mutableStateOf(AppDestination.DASHBOARD) }

    LaunchedEffect(viewModel) {
        viewModel.toastEvents.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    // Handle system back press on Settings to return cleanly to Dashboard
    BackHandler(enabled = currentDestination != AppDestination.DASHBOARD) {
        currentDestination = AppDestination.DASHBOARD
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                )
            },
            bottomBar = {
                if (!useNavigationRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                    ) {
                        NavigationBarItem(
                            selected = currentDestination == AppDestination.DASHBOARD,
                            onClick = { currentDestination = AppDestination.DASHBOARD },
                            icon = {
                                Icon(
                                    imageVector = if (currentDestination == AppDestination.DASHBOARD) {
                                        Icons.Filled.Dns
                                    } else {
                                        Icons.Outlined.Dns
                                    },
                                    contentDescription = stringResource(R.string.nav_dashboard),
                                )
                            },
                            label = { Text(stringResource(R.string.nav_dashboard)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.testTag("nav_dashboard_tab"),
                        )
                        NavigationBarItem(
                            selected = currentDestination == AppDestination.SETTINGS,
                            onClick = { currentDestination = AppDestination.SETTINGS },
                            icon = {
                                Icon(
                                    imageVector = if (currentDestination == AppDestination.SETTINGS) {
                                        Icons.Filled.Settings
                                    } else {
                                        Icons.Outlined.Settings
                                    },
                                    contentDescription = stringResource(R.string.nav_settings),
                                )
                            },
                            label = { Text(stringResource(R.string.nav_settings)) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.testTag("nav_settings_tab"),
                        )
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding(),
                    ) {
                        NavigationRailItem(
                            selected = currentDestination == AppDestination.DASHBOARD,
                            onClick = { currentDestination = AppDestination.DASHBOARD },
                            icon = {
                                Icon(
                                    imageVector = if (currentDestination == AppDestination.DASHBOARD) {
                                        Icons.Filled.Dns
                                    } else {
                                        Icons.Outlined.Dns
                                    },
                                    contentDescription = stringResource(R.string.nav_dashboard),
                                )
                            },
                            label = { Text(stringResource(R.string.nav_dashboard)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.testTag("rail_dashboard_tab"),
                        )
                        NavigationRailItem(
                            selected = currentDestination == AppDestination.SETTINGS,
                            onClick = { currentDestination = AppDestination.SETTINGS },
                            icon = {
                                Icon(
                                    imageVector = if (currentDestination == AppDestination.SETTINGS) {
                                        Icons.Filled.Settings
                                    } else {
                                        Icons.Outlined.Settings
                                    },
                                    contentDescription = stringResource(R.string.nav_settings),
                                )
                            },
                            label = { Text(stringResource(R.string.nav_settings)) },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                            modifier = Modifier.testTag("rail_settings_tab"),
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    when (currentDestination) {
                        AppDestination.DASHBOARD -> {
                            DashboardScreen(
                                settings = uiState.savedSettings,
                                savedServers = uiState.savedServers,
                                queryState = uiState.queryState,
                                onSelectServer = viewModel::onSelectServer,
                                onRefreshClick = viewModel::checkOnlinePlayers,
                                onOpenSettingsClick = { currentDestination = AppDestination.SETTINGS },
                            )
                        }

                        AppDestination.SETTINGS -> {
                            SettingsScreen(
                                form = uiState.form,
                                savedServers = uiState.savedServers,
                                testState = uiState.testState,
                                onSelectServer = viewModel::onSelectServer,
                                onAddNewServer = viewModel::onStartNewServer,
                                onDeleteSelectedServer = viewModel::onDeleteSelectedServer,
                                onServerNameChange = viewModel::onServerNameChange,
                                onServerIpChange = viewModel::onServerIpChange,
                                onPortChange = viewModel::onPortChange,
                                onUsernameChange = viewModel::onUsernameChange,
                                onKeyLocationChange = viewModel::onKeyLocationChange,
                                onPassphraseChange = viewModel::onPassphraseChange,
                                onScriptPathChange = viewModel::onScriptPathChange,
                                onScriptNameChange = viewModel::onScriptNameChange,
                                onImportKeyUri = viewModel::importPrivateKey,
                                onImportKeyText = viewModel::importPrivateKeyText,
                                onClearKey = viewModel::clearPrivateKey,
                                onTestConnection = viewModel::testConnection,
                                onSaveSettings = viewModel::saveSettings,
                                onForgetTrustedHost = viewModel::forgetTrustedHostKey,
                            )
                        }
                    }
                }
            }
        }
    }
}

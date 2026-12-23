package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.gaming.GameModeHelper
import com.example.ui.navigation.AppRoute
import com.example.ui.screens.CodmModeScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.TunnelDetailScreen
import com.example.ui.screens.TunnelEditorScreen
import com.example.ui.screens.TunnelsScreen
import com.example.wireguard.LogCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class NavTab(
    val route: AppRoute,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
)

private val primaryTabs = listOf(
    NavTab(AppRoute.Dashboard, R.string.nav_dashboard, Icons.Rounded.Shield, Icons.Outlined.Shield, "nav_dashboard"),
    NavTab(AppRoute.CodmMode, R.string.nav_codm, Icons.Rounded.SportsEsports, Icons.Outlined.SportsEsports, "nav_codm"),
    NavTab(AppRoute.Servers, R.string.nav_servers, Icons.Rounded.Dns, Icons.Outlined.Dns, "nav_servers"),
    NavTab(AppRoute.Diagnostics, R.string.nav_diagnostics, Icons.Rounded.Speed, Icons.Outlined.Speed, "nav_diagnostics")
)

@Composable
fun AegisWgApp(viewModel: MainViewModel) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()

    var pendingExportContent by remember { mutableStateOf<String?>(null) }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onVpnPermissionResult(result.resultCode == Activity.RESULT_OK)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.logInfo(LogCategory.PERMISSION, "POST_NOTIFICATIONS permission granted.")
        }
    }

    val importConfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val readResult = withContext(Dispatchers.IO) {
                    runCatching {
                        val fileName = queryDisplayName(context, uri) ?: "imported-tunnel"
                        val content = context.contentResolver.openInputStream(uri)
                            ?.bufferedReader()
                            ?.use { it.readText() }
                            .orEmpty()
                        fileName to content
                    }
                }
                readResult.onSuccess { (fileName, content) ->
                    if (content.isBlank()) {
                        snackbarHostState.showSnackbar("Selected file is empty.")
                    } else {
                        viewModel.importTunnelText(fileName, content)
                    }
                }.onFailure { err ->
                    snackbarHostState.showSnackbar("Failed to read file: ${err.message}")
                }
            }
        }
    }

    val exportConfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri: Uri? ->
        val content = pendingExportContent
        pendingExportContent = null
        if (uri != null && content != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)
                            ?.bufferedWriter()
                            ?.use { it.write(content) }
                    }
                }
                res.onSuccess { snackbarHostState.showSnackbar("Exported .conf file.") }
                    .onFailure { snackbarHostState.showSnackbar("Export failed: ${it.message}") }
            }
        }
    }

    val launchGameSafe: (String) -> Unit = { pkg ->
        val launched = GameModeHelper.launchGame(context, pkg)
        if (!launched) {
            scope.launch { snackbarHostState.showSnackbar("Selected game ($pkg) is not installed on this device.") }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is UiEvent.RequestVpnPermission -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                    ) {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                    vpnPermissionLauncher.launch(event.intent)
                }
                is UiEvent.ExportTunnelFile -> {
                    pendingExportContent = event.content
                    exportConfLauncher.launch(event.suggestedFileName)
                }
                is UiEvent.LaunchGame -> launchGameSafe(event.packageName)
            }
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = navBackStackEntry?.destination
    val isTopLevel = currentDest == null || primaryTabs.any { currentDest.hasRoute(it.route::class) }

    val onNavigateTab: (AppRoute) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    val onImportConf: () -> Unit = {
        importConfLauncher.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            bottomBar = {
                if (isTopLevel && !useRail) {
                    NavigationBar(
                        windowInsets = WindowInsets.navigationBars,
                        containerColor = MaterialTheme.colorScheme.surface
                    ) {
                        primaryTabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { onNavigateTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isTopLevel && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        primaryTabs.forEach { tab ->
                            val selected = currentDest?.hasRoute(tab.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { onNavigateTab(tab.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = { Text(stringResource(tab.labelRes)) },
                                modifier = Modifier.testTag(tab.testTag)
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = AppRoute.Dashboard,
                    modifier = Modifier.weight(1f)
                ) {
                    composable<AppRoute.Dashboard> {
                        DashboardScreen(
                            uiState = uiState,
                            onToggleTunnel = viewModel::toggleTunnel,
                            onOpenServers = { onNavigateTab(AppRoute.Servers) },
                            onOpenCodmMode = { onNavigateTab(AppRoute.CodmMode) },
                            onCreateTunnel = { navController.navigate(AppRoute.TunnelEditor()) },
                            onImportConf = onImportConf,
                            onDismissError = viewModel::clearRuntimeError
                        )
                    }

                    composable<AppRoute.CodmMode> {
                        CodmModeScreen(
                            uiState = uiState,
                            onConnectAndLaunch = { tunnel, launch -> viewModel.connectTunnel(tunnel, launch) },
                            onLaunchGame = launchGameSafe,
                            onSelectGame = viewModel::setSelectedGame,
                            onSetRoutingMode = viewModel::setRoutingMode,
                            onSetDnsPreset = viewModel::setDnsPreset,
                            onSetCustomDns = viewModel::setCustomDnsOverride,
                            onSetStabilityNotification = viewModel::setStabilityNotificationEnabled,
                            onCaptureSnapshot = viewModel::captureCurrentSnapshot,
                            onOpenServers = { onNavigateTab(AppRoute.Servers) }
                        )
                    }

                    composable<AppRoute.Servers> {
                        TunnelsScreen(
                            uiState = uiState,
                            onToggleTunnel = viewModel::toggleTunnel,
                            onOpenDetail = { id ->
                                viewModel.selectTunnel(id)
                                navController.navigate(AppRoute.TunnelDetail(id))
                            },
                            onCreateTunnel = { navController.navigate(AppRoute.TunnelEditor()) },
                            onImportConfFile = onImportConf,
                            onPasteConfig = { name, raw -> viewModel.importTunnelText(name, raw) }
                        )
                    }

                    composable<AppRoute.Diagnostics> {
                        DiagnosticsScreen(
                            uiState = uiState,
                            logs = logs,
                            onRunSpeedTest = viewModel::runSpeedTest,
                            onCancelSpeedTest = viewModel::cancelSpeedTest,
                            onSetSpeedTestSizeMb = viewModel::setSpeedTestSizeMb,
                            onSetProbeTarget = viewModel::setProbeTarget,
                            onSetThemeMode = viewModel::setThemeMode,
                            onSetRedactKeys = viewModel::setRedactKeysInUi,
                            onSetAutoResumeAlwaysOn = viewModel::setAutoResumeAlwaysOn,
                            onCopyLogs = viewModel::formatLogsForClipboard,
                            onClearLogs = viewModel::clearLogs,
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }

                    composable<AppRoute.TunnelDetail> { backStackEntry ->
                        val args = backStackEntry.toRoute<AppRoute.TunnelDetail>()
                        val tunnel = uiState.tunnels.firstOrNull { it.id == args.tunnelId }
                        val decrypted = remember(tunnel?.id, tunnel?.wgQuickConfig) {
                            tunnel?.let { viewModel.decryptConfig(it).getOrNull() }
                        }
                        TunnelDetailScreen(
                            tunnel = tunnel,
                            decryptedConfig = decrypted,
                            runtime = uiState.runtime,
                            redactKeysByDefault = uiState.preferences.redactKeysInUi,
                            onBack = { navController.popBackStack() },
                            onToggleTunnel = viewModel::toggleTunnel,
                            onEditTunnel = { id -> navController.navigate(AppRoute.TunnelEditor(tunnelId = id)) },
                            onExportTunnel = viewModel::requestExportTunnel,
                            onDeleteTunnel = { entity ->
                                viewModel.deleteTunnel(entity) { navController.popBackStack() }
                            },
                            onShowMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }

                    composable<AppRoute.TunnelEditor> { backStackEntry ->
                        val args = backStackEntry.toRoute<AppRoute.TunnelEditor>()
                        val existing = args.tunnelId?.let { id -> uiState.tunnels.firstOrNull { it.id == id } }
                        val decrypted = remember(existing?.id, existing?.wgQuickConfig, args.initialRawConfig) {
                            existing?.let { viewModel.decryptConfig(it).getOrNull() } ?: args.initialRawConfig
                        }
                        TunnelEditorScreen(
                            existingTunnel = existing,
                            initialName = args.initialName,
                            initialRawConfig = decrypted,
                            defaultDns = uiState.preferences.defaultDns,
                            defaultMtu = uiState.preferences.defaultMtu,
                            onSave = viewModel::saveTunnel,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()
}

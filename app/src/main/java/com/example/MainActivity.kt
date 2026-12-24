package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Radar
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.VpnProfileEntity
import com.example.ui.MainViewModel
import com.example.ui.components.FlowBrandHeader
import com.example.ui.screens.ConfigsScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LogsScreen
import com.example.ui.screens.ProfileEditorSheet
import com.example.ui.screens.ScannerScreen
import com.example.ui.screens.ServersScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.FlowVpnXTheme
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.SurfaceDark
import com.example.ui.theme.SurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import java.util.Locale

private enum class AppDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home),
    CONFIGS("configs", R.string.nav_configs, Icons.Filled.Description, Icons.Outlined.Description),
    SERVERS("servers", R.string.nav_servers, Icons.Filled.Dns, Icons.Outlined.Dns),
    SCANNER("scanner", R.string.nav_scanner, Icons.Filled.Radar, Icons.Outlined.Radar),
    LOGS("logs", R.string.nav_logs, Icons.Filled.Terminal, Icons.Outlined.Terminal)
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory(application)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FlowVpnXTheme {
                FlowVpnRoot(viewModel = viewModel)
            }
        }
    }
}

@Composable
private fun FlowVpnRoot(viewModel: MainViewModel) {
    val context = LocalContext.current
    val tunnelState by viewModel.tunnelState.collectAsStateWithLifecycle()
    val trafficStats by viewModel.trafficStats.collectAsStateWithLifecycle()
    val profiles by viewModel.profiles.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val networkSnapshot by viewModel.networkSnapshot.collectAsStateWithLifecycle()
    val diagnosticChecks by viewModel.diagnosticChecks.collectAsStateWithLifecycle()
    val isRunningDiagnostics by viewModel.isRunningDiagnostics.collectAsStateWithLifecycle()
    val lanDevices by viewModel.lanDevices.collectAsStateWithLifecycle()
    val isScanningLan by viewModel.isScanningLan.collectAsStateWithLifecycle()
    val lanScanProgress by viewModel.lanScanProgress.collectAsStateWithLifecycle()
    val cveQuery by viewModel.cveQuery.collectAsStateWithLifecycle()
    val cveResults by viewModel.cveResults.collectAsStateWithLifecycle()
    val testingIds by viewModel.testingProfileIds.collectAsStateWithLifecycle()
    val isTestingLiveQuery by viewModel.isTestingLiveQuery.collectAsStateWithLifecycle()
    val lastImportOutcome by viewModel.lastImportOutcome.collectAsStateWithLifecycle()
    val pendingExport by viewModel.pendingExportContent.collectAsStateWithLifecycle()

    var currentTab by remember { mutableStateOf(AppDestination.HOME) }
    var showSettings by remember { mutableStateOf(false) }
    var editingProfile by remember { mutableStateOf<VpnProfileEntity?>(null) }
    var showEditorSheet by remember { mutableStateOf(false) }
    var pendingConnectProfile by remember { mutableStateOf<VpnProfileEntity?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Tunnel works regardless; notification shows if granted */ }

    val vpnPrepareLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val profile = pendingConnectProfile
        pendingConnectProfile = null
        if (result.resultCode == Activity.RESULT_OK && profile != null) {
            viewModel.startTunnel(profile)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importConfigFromUri(context, uri)
            currentTab = AppDestination.CONFIGS
            showSettings = false
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        if (uri != null) {
            viewModel.writePendingExport(context, uri)
        } else {
            viewModel.clearPendingExport()
        }
    }

    LaunchedEffect(pendingExport) {
        pendingExport?.let { (filename, _) ->
            exportLauncher.launch(filename)
        }
    }

    fun requestVpnConnect(profile: VpnProfileEntity) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        val prepareIntent = VpnService.prepare(context)
        if (prepareIntent != null) {
            pendingConnectProfile = profile
            vpnPrepareLauncher.launch(prepareIntent)
        } else {
            viewModel.startTunnel(profile)
        }
    }

    val activeProfile = remember(profiles, settings.activeProfileId) {
        profiles.firstOrNull { it.id == settings.activeProfileId } ?: profiles.firstOrNull()
    }

    val isRtl = settings.languageTag == "ar"
    val layoutDirection = if (isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val localizedContext = remember(context, settings.languageTag) {
        context.withLocale(settings.languageTag)
    }

    if (showSettings) {
        BackHandler { showSettings = false }
    } else if (currentTab != AppDestination.HOME) {
        BackHandler { currentTab = AppDestination.HOME }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides layoutDirection,
        LocalContext provides localizedContext
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(ObsidianBg),
            containerColor = ObsidianBg,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                FlowBrandHeader(
                    isOnline = networkSnapshot.isOnline,
                    isSettingsActive = showSettings,
                    onSettingsClick = { showSettings = !showSettings },
                    modifier = Modifier.windowInsetsPadding(WindowInsets(top = 0.dp))
                )
            },
            bottomBar = {
                if (!showSettings) {
                    NavigationBar(
                        containerColor = SurfaceDark,
                        contentColor = TextPrimary
                    ) {
                        AppDestination.entries.forEach { destination ->
                            val selected = currentTab == destination
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = destination },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) destination.selectedIcon else destination.unselectedIcon,
                                        contentDescription = stringResource(destination.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(destination.labelRes),
                                        maxLines = 1
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = ElectricBlue,
                                    selectedTextColor = ElectricBlue,
                                    unselectedIconColor = TextMuted,
                                    unselectedTextColor = TextMuted,
                                    indicatorColor = SurfaceElevated
                                ),
                                modifier = Modifier.testTag("nav_${destination.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showSettings) {
                    SettingsScreen(
                        settings = settings,
                        onBack = { showSettings = false },
                        onAutoReconnectChange = viewModel::updateAutoReconnect,
                        onTimeoutChange = viewModel::updateTimeout,
                        onDnsSave = viewModel::updateDns,
                        onMtuChange = viewModel::updateMtu,
                        onBatterySaverChange = viewModel::updateBatterySaver,
                        onRouteIpv6Change = viewModel::updateRouteIpv6,
                        onLanguageChange = viewModel::updateLanguage
                    )
                } else {
                    when (currentTab) {
                        AppDestination.HOME -> HomeScreen(
                            tunnelState = tunnelState,
                            trafficStats = trafficStats,
                            activeProfile = activeProfile,
                            networkSnapshot = networkSnapshot,
                            isTestingLiveQuery = isTestingLiveQuery,
                            onConnectClick = { requestVpnConnect(it) },
                            onDisconnectClick = viewModel::stopTunnel,
                            onTestQueryClick = viewModel::sendLiveTestQuery,
                            onOpenConfigs = { currentTab = AppDestination.CONFIGS },
                            onOpenServers = { currentTab = AppDestination.SERVERS },
                            onOpenScanner = { currentTab = AppDestination.SCANNER },
                            onImportClick = { importLauncher.launch(arrayOf("*/*")) }
                        )
                        AppDestination.CONFIGS -> ConfigsScreen(
                            profiles = profiles,
                            activeProfileId = activeProfile?.id,
                            testingIds = testingIds,
                            lastImportOutcome = lastImportOutcome,
                            onImportClick = { importLauncher.launch(arrayOf("*/*")) },
                            onCreateClick = {
                                editingProfile = null
                                showEditorSheet = true
                            },
                            onEditClick = { profile ->
                                editingProfile = profile
                                showEditorSheet = true
                            },
                            onExportClick = viewModel::prepareProfileExport,
                            onDeleteClick = viewModel::deleteProfile,
                            onTestClick = viewModel::testProfileConnectivity,
                            onSelectClick = { profile ->
                                viewModel.selectActiveProfile(profile.id)
                                currentTab = AppDestination.HOME
                            },
                            onAddTemplate = viewModel::addEditableTemplate,
                            onDismissImportNotice = viewModel::dismissImportOutcome
                        )
                        AppDestination.SERVERS -> ServersScreen(
                            profiles = profiles,
                            activeProfileId = activeProfile?.id,
                            testingIds = testingIds,
                            onSelectServer = { profile ->
                                viewModel.selectActiveProfile(profile.id)
                                currentTab = AppDestination.HOME
                            },
                            onTestServer = viewModel::testProfileConnectivity,
                            onTestAll = viewModel::testAllProfiles,
                            onAddServer = {
                                editingProfile = null
                                showEditorSheet = true
                            }
                        )
                        AppDestination.SCANNER -> ScannerScreen(
                            networkSnapshot = networkSnapshot,
                            diagnosticChecks = diagnosticChecks,
                            isRunningDiagnostics = isRunningDiagnostics,
                            lanDevices = lanDevices,
                            isScanningLan = isScanningLan,
                            lanScanProgress = lanScanProgress,
                            cveQuery = cveQuery,
                            cveResults = cveResults,
                            onRunDiagnostics = viewModel::runDiagnostics,
                            onScanLan = viewModel::scanAuthorizedLan,
                            onCveQueryChange = viewModel::updateCveQuery
                        )
                        AppDestination.LOGS -> LogsScreen(
                            logs = logs,
                            onExportLogs = viewModel::prepareLogsExport,
                            onClearLogs = viewModel::clearLogs
                        )
                    }
                }
            }
        }

        if (showEditorSheet) {
            ProfileEditorSheet(
                initialProfile = editingProfile,
                defaultDns = settings.defaultDns,
                secondaryDns = settings.secondaryDns,
                defaultMtu = settings.mtu,
                onDismiss = { showEditorSheet = false },
                onSave = { profile -> viewModel.saveProfile(profile) }
            )
        }
    }
}

private fun Context.withLocale(languageTag: String): Context {
    val locale = Locale.forLanguageTag(languageTag)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return createConfigurationContext(config)
}

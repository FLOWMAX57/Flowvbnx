package com.example.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.FlowVpnApp
import com.example.data.local.ConnectionLogEntity
import com.example.data.local.CveEntryEntity
import com.example.data.local.VpnProfileEntity
import com.example.data.model.AppSettings
import com.example.data.model.ConfigImportOutcome
import com.example.data.model.DiagnosticCheck
import com.example.data.model.LanDevice
import com.example.data.model.LogLevel
import com.example.data.model.NetworkSnapshot
import com.example.data.model.TrafficStats
import com.example.data.model.TunnelProtocol
import com.example.data.model.TunnelState
import com.example.data.model.ValidationResult
import com.example.utils.ConfigParserRegistry
import com.example.utils.ConfigValidator
import com.example.utils.NetworkAnalyzer
import com.example.vpn.FlowVpnService
import com.example.vpn.TunnelTransport
import com.example.vpn.VpnRuntimeState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as FlowVpnApp
    private val repository = app.container.repository
    private val settingsStore = app.container.settingsStore
    private val transport = TunnelTransport()

    val tunnelState: StateFlow<TunnelState> = VpnRuntimeState.tunnelState
    val trafficStats: StateFlow<TrafficStats> = VpnRuntimeState.trafficStats

    val profiles: StateFlow<List<VpnProfileEntity>> = repository.profiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val logs: StateFlow<List<ConnectionLogEntity>> = repository.recentLogs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val settings: StateFlow<AppSettings> = settingsStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), AppSettings())

    private val _cveQuery = MutableStateFlow("")
    val cveQuery: StateFlow<String> = _cveQuery.asStateFlow()

    val cveResults: StateFlow<List<CveEntryEntity>> = _cveQuery
        .flatMapLatest { repository.searchCves(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _networkSnapshot = MutableStateFlow(NetworkAnalyzer.inspectNetwork(application))
    val networkSnapshot: StateFlow<NetworkSnapshot> = _networkSnapshot.asStateFlow()

    private val _diagnosticChecks = MutableStateFlow<List<DiagnosticCheck>>(emptyList())
    val diagnosticChecks: StateFlow<List<DiagnosticCheck>> = _diagnosticChecks.asStateFlow()

    private val _isRunningDiagnostics = MutableStateFlow(false)
    val isRunningDiagnostics: StateFlow<Boolean> = _isRunningDiagnostics.asStateFlow()

    private val _lanDevices = MutableStateFlow<List<LanDevice>>(emptyList())
    val lanDevices: StateFlow<List<LanDevice>> = _lanDevices.asStateFlow()

    private val _isScanningLan = MutableStateFlow(false)
    val isScanningLan: StateFlow<Boolean> = _isScanningLan.asStateFlow()

    private val _lanScanProgress = MutableStateFlow(0f)
    val lanScanProgress: StateFlow<Float> = _lanScanProgress.asStateFlow()

    private val _testingProfileIds = MutableStateFlow<Set<Long>>(emptySet())
    val testingProfileIds: StateFlow<Set<Long>> = _testingProfileIds.asStateFlow()

    private val _pendingExportContent = MutableStateFlow<Pair<String, String>?>(null)
    val pendingExportContent: StateFlow<Pair<String, String>?> = _pendingExportContent.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage = _toastMessage.asSharedFlow()

    private val _lastImportOutcome = MutableStateFlow<ConfigImportOutcome?>(null)
    val lastImportOutcome: StateFlow<ConfigImportOutcome?> = _lastImportOutcome.asStateFlow()

    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    init {
        registerNetworkObserver()
        viewModelScope.launch {
            repository.ensureSeeded()
            if (repository.getLogsSnapshot().isEmpty()) {
                repository.log(LogLevel.INFO, "SYS", "FLOW VPN X ready with 4 built-in encrypted DoH tunnel servers.")
            }
        }
    }

    private val _isTestingLiveQuery = MutableStateFlow(false)
    val isTestingLiveQuery: StateFlow<Boolean> = _isTestingLiveQuery.asStateFlow()

    fun sendLiveTestQuery() {
        if (_isTestingLiveQuery.value) return
        val profile = getActiveProfile()
        if (profile == null) {
            _toastMessage.tryEmit("No active profile selected.")
            return
        }
        viewModelScope.launch {
            if (!NetworkAnalyzer.isInternetAvailable(app)) {
                _toastMessage.tryEmit("Offline: No internet connection available.")
                return@launch
            }
            _isTestingLiveQuery.value = true
            try {
                val engine = if (TunnelProtocol.fromString(profile.protocol) == TunnelProtocol.DOH_TUNNEL) {
                    com.example.vpn.DohTunnelEngine.fromProfile(profile, 8, null)
                } else {
                    com.example.vpn.DohTunnelEngine(
                        host = "cloudflare-dns.com",
                        port = 443,
                        path = "/dns-query",
                        primaryDnsBootstrap = settings.value.defaultDns,
                        secondaryDnsBootstrap = settings.value.secondaryDns,
                        timeoutSec = 8,
                        vpnService = null
                    )
                }
                val result = engine.probe("cloudflare.com")
                engine.close()
                if (result.success) {
                    repository.updatePing(profile.id, result.rttMs)
                    val msg = "${result.resolvedSummary} (${result.rttMs ?: 0} ms)"
                    repository.log(LogLevel.SUCCESS, "LIVE", msg)
                    _toastMessage.tryEmit(msg)
                } else {
                    val err = result.error ?: "DNS test query failed"
                    repository.log(LogLevel.ERROR, "LIVE", err)
                    _toastMessage.tryEmit(err)
                }
            } finally {
                _isTestingLiveQuery.value = false
            }
        }
    }

    private fun registerNetworkObserver() {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                _networkSnapshot.value = NetworkAnalyzer.inspectNetwork(app)
            }

            override fun onLost(network: Network) {
                _networkSnapshot.value = NetworkAnalyzer.inspectNetwork(app)
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                _networkSnapshot.value = NetworkAnalyzer.inspectNetwork(app)
            }
        }
        networkCallback = callback
        runCatching {
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(request, callback)
        }
    }

    fun refreshNetwork() {
        _networkSnapshot.value = NetworkAnalyzer.inspectNetwork(app)
    }

    fun selectActiveProfile(profileId: Long) {
        viewModelScope.launch {
            settingsStore.setActiveProfileId(profileId)
            val p = repository.getProfile(profileId)
            if (p != null) {
                repository.log(LogLevel.INFO, "CFG", "Selected active profile '${p.name}' (${p.protocol})")
            }
        }
    }

    fun getActiveProfile(): VpnProfileEntity? {
        val id = settings.value.activeProfileId ?: return profiles.value.firstOrNull()
        return profiles.value.firstOrNull { it.id == id } ?: profiles.value.firstOrNull()
    }

    fun startTunnel(profile: VpnProfileEntity) {
        val validation = ConfigValidator.validate(profile)
        if (!validation.isValid) {
            val msg = validation.errors.first()
            _toastMessage.tryEmit("Invalid profile: $msg")
            viewModelScope.launch {
                repository.log(LogLevel.ERROR, "VAL", "Blocked connect for '${profile.name}': $msg")
            }
            return
        }
        if (!NetworkAnalyzer.isInternetAvailable(app)) {
            _toastMessage.tryEmit("Offline: No internet connection available.")
            viewModelScope.launch {
                repository.log(LogLevel.WARN, "NET", "Cannot establish tunnel while offline.")
            }
            return
        }
        viewModelScope.launch {
            settingsStore.setActiveProfileId(profile.id)
        }
        FlowVpnService.start(app, profile.id)
    }

    fun stopTunnel() {
        FlowVpnService.stop(app)
    }

    fun saveProfile(profile: VpnProfileEntity, onSaved: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            val id = repository.saveProfile(profile)
            if (settings.value.activeProfileId == null) {
                settingsStore.setActiveProfileId(id)
            }
            repository.log(LogLevel.SUCCESS, "CFG", "Saved profile '${profile.name}' (${profile.protocol}).")
            _toastMessage.tryEmit("Saved '${profile.name}'")
            onSaved?.invoke(id)
        }
    }

    fun deleteProfile(profile: VpnProfileEntity) {
        viewModelScope.launch {
            repository.deleteProfile(profile)
            if (settings.value.activeProfileId == profile.id) {
                settingsStore.setActiveProfileId(null)
            }
            repository.log(LogLevel.INFO, "CFG", "Deleted profile '${profile.name}'.")
            _toastMessage.tryEmit("Deleted '${profile.name}'")
        }
    }

    fun addEditableTemplate(protocol: TunnelProtocol) {
        val tpl = VpnProfileEntity(
            name = "${protocol.shortCode} Template",
            protocol = protocol.name,
            host = "your-server.example.com",
            port = protocol.defaultPort,
            useTls = protocol.supportsTls,
            dnsPrimary = settings.value.defaultDns,
            dnsSecondary = settings.value.secondaryDns,
            mtu = settings.value.mtu,
            isTemplate = true,
            notes = "Editable template. Replace host, port, and credentials with your authorized server."
        )
        saveProfile(tpl)
    }

    fun validateProfile(profile: VpnProfileEntity): ValidationResult {
        val result = ConfigValidator.validate(profile)
        viewModelScope.launch {
            if (result.isValid) {
                val warnNote = if (result.warnings.isNotEmpty()) " (${result.warnings.size} warnings)" else ""
                repository.log(LogLevel.SUCCESS, "VAL", "Profile '${profile.name}' valid$warnNote.")
            } else {
                repository.log(LogLevel.ERROR, "VAL", "Profile '${profile.name}': ${result.errors.joinToString("; ")}")
            }
        }
        return result
    }

    fun testProfileConnectivity(profile: VpnProfileEntity) {
        if (profile.id in _testingProfileIds.value) return
        viewModelScope.launch {
            if (!NetworkAnalyzer.isInternetAvailable(app)) {
                _toastMessage.tryEmit("Offline: cannot test remote server.")
                return@launch
            }
            _testingProfileIds.value = _testingProfileIds.value + profile.id
            repository.log(LogLevel.INFO, "TEST", "Testing ${profile.protocol} connectivity to ${profile.host}:${profile.port}…")
            val result = transport.establish(profile, settings.value.connectionTimeoutSec.coerceAtMost(10), null)
            runCatching { result.sessionResource?.close() }
            if (result.success) {
                repository.updatePing(profile.id, result.rttMs)
                repository.log(LogLevel.SUCCESS, "TEST", "${profile.name}: ${result.detail} (${result.rttMs ?: "?"} ms)")
                _toastMessage.tryEmit("${profile.name}: Reachable (${result.rttMs ?: 0} ms)")
            } else {
                repository.updatePing(profile.id, null)
                repository.log(LogLevel.ERROR, "TEST", "${profile.name}: ${result.detail}")
                _toastMessage.tryEmit("Failed: ${result.detail}")
            }
            _testingProfileIds.value = _testingProfileIds.value - profile.id
        }
    }

    fun testAllProfiles() {
        val current = profiles.value
        if (current.isEmpty()) {
            _toastMessage.tryEmit("No saved profiles to test.")
            return
        }
        current.forEach { testProfileConnectivity(it) }
    }

    fun importConfigFromUri(context: Context, uri: Uri) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                try {
                    val filename = queryDisplayName(context, uri) ?: "imported.json"
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext ConfigImportOutcome(
                            format = com.example.data.model.ConfigFormat.UNKNOWN,
                            success = false,
                            message = "Unable to read selected file."
                        )
                    if (bytes.size > 1024 * 1024) {
                        return@withContext ConfigImportOutcome(
                            format = com.example.data.model.ConfigFormat.UNKNOWN,
                            success = false,
                            message = "File exceeds 1 MB configuration limit."
                        )
                    }
                    ConfigParserRegistry.parse(filename, bytes)
                } catch (e: Exception) {
                    ConfigImportOutcome(
                        format = com.example.data.model.ConfigFormat.UNKNOWN,
                        success = false,
                        message = "Import failed: ${e.message}"
                    )
                }
            }

            _lastImportOutcome.value = outcome
            if (outcome.success && outcome.profile != null) {
                val id = repository.saveProfile(outcome.profile)
                settingsStore.setActiveProfileId(id)
                repository.log(
                    if (outcome.requiresManualCompletion) LogLevel.WARN else LogLevel.SUCCESS,
                    "IMP",
                    outcome.message
                )
            } else {
                repository.log(LogLevel.ERROR, "IMP", outcome.message)
            }
            _toastMessage.tryEmit(outcome.message)
        }
    }

    fun dismissImportOutcome() {
        _lastImportOutcome.value = null
    }

    fun prepareProfileExport(profile: VpnProfileEntity) {
        val isWg = TunnelProtocol.fromString(profile.protocol) == TunnelProtocol.WIREGUARD
        val ext = if (isWg) "conf" else "json"
        val safeName = profile.name.replace(Regex("[^a-zA-Z0-9_-]"), "_").lowercase().ifBlank { "profile" }
        val content = ConfigParserRegistry.exportProfile(profile, asWireGuard = isWg)
        _pendingExportContent.value = "$safeName.$ext" to content
    }

    fun prepareLogsExport() {
        viewModelScope.launch {
            val content = ConfigParserRegistry.exportLogs(repository.getLogsSnapshot())
            _pendingExportContent.value = "flow_vpn_x_logs.txt" to content
        }
    }

    fun writePendingExport(context: Context, uri: Uri) {
        val payload = _pendingExportContent.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(payload.second.toByteArray(Charsets.UTF_8))
                }
                repository.log(LogLevel.SUCCESS, "EXP", "Exported ${payload.first}")
                _toastMessage.tryEmit("Exported ${payload.first}")
            } catch (e: Exception) {
                repository.log(LogLevel.ERROR, "EXP", "Export failed: ${e.message}")
                _toastMessage.tryEmit("Export failed: ${e.message}")
            } finally {
                _pendingExportContent.value = null
            }
        }
    }

    fun clearPendingExport() {
        _pendingExportContent.value = null
    }

    fun runDiagnostics() {
        if (_isRunningDiagnostics.value) return
        viewModelScope.launch {
            _isRunningDiagnostics.value = true
            refreshNetwork()
            val results = NetworkAnalyzer.runDiagnosticSuite(app, getActiveProfile())
            _diagnosticChecks.value = results
            val passedCount = results.count { it.passed }
            repository.log(LogLevel.INFO, "DIAG", "Diagnostic completed: $passedCount/${results.size} checks passed.")
            _isRunningDiagnostics.value = false
        }
    }

    fun scanAuthorizedLan() {
        if (_isScanningLan.value) return
        viewModelScope.launch {
            refreshNetwork()
            if (_networkSnapshot.value.subnetPrefix == null) {
                _toastMessage.tryEmit("Connect to a Wi-Fi / LAN network to scan local devices.")
                return@launch
            }
            _isScanningLan.value = true
            _lanScanProgress.value = 0f
            _lanDevices.value = emptyList()
            repository.log(LogLevel.INFO, "LAN", "Authorized subnet scan started on ${_networkSnapshot.value.subnetPrefix}.0/24")
            val devices = NetworkAnalyzer.scanAuthorizedLan(app) { progress ->
                _lanScanProgress.value = progress
            }
            _lanDevices.value = devices
            repository.log(LogLevel.SUCCESS, "LAN", "Scan completed: ${devices.size} active device(s) detected.")
            _isScanningLan.value = false
        }
    }

    fun updateCveQuery(query: String) {
        _cveQuery.value = query
    }

    fun clearLogs() {
        viewModelScope.launch {
            repository.clearLogs()
            repository.log(LogLevel.INFO, "SYS", "Logs cleared.")
        }
    }

    fun updateAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setAutoReconnect(enabled) }
    }

    fun updateTimeout(seconds: Int) {
        viewModelScope.launch { settingsStore.setConnectionTimeout(seconds) }
    }

    fun updateDns(primary: String, secondary: String) {
        viewModelScope.launch {
            if (!ConfigValidator.isValidIpv4(primary.trim())) {
                _toastMessage.tryEmit("Primary DNS must be a valid IPv4 address.")
                return@launch
            }
            settingsStore.setDns(primary, secondary)
            _toastMessage.tryEmit("DNS settings saved.")
        }
    }

    fun updateMtu(mtu: Int) {
        viewModelScope.launch { settingsStore.setMtu(mtu) }
    }

    fun updateBatterySaver(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setBatterySaver(enabled) }
    }

    fun updateRouteIpv6(enabled: Boolean) {
        viewModelScope.launch { settingsStore.setRouteIpv6Safely(enabled) }
    }

    fun updateLanguage(tag: String) {
        viewModelScope.launch { settingsStore.setLanguageTag(tag) }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
        }.getOrNull()
    }

    override fun onCleared() {
        val cb = networkCallback
        if (cb != null) {
            runCatching { app.getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
        }
        super.onCleared()
    }

    class Factory(private val application: Application) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(application) as T
        }
    }
}

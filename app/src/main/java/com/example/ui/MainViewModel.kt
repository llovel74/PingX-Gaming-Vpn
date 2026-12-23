package com.example.ui

import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.DnsPreset
import com.example.data.PreferencesRepository
import com.example.data.RoutingMode
import com.example.data.ThemeMode
import com.example.data.TunnelEntity
import com.example.data.TunnelRepository
import com.example.data.UserPreferences
import com.example.gaming.GamePackageInfo
import com.example.gaming.GamingNotificationHelper
import com.example.network.NetworkTelemetryEngine
import com.example.network.NetworkTelemetryState
import com.example.wireguard.ConnectionPhase
import com.example.wireguard.LogCategory
import com.example.wireguard.LogEntry
import com.example.wireguard.LogSeverity
import com.example.wireguard.TunnelRuntimeState
import com.example.wireguard.WgConfigHelper
import com.example.wireguard.WireGuardManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface UiEvent {
    data class ShowMessage(val message: String, val isError: Boolean = false) : UiEvent
    data class RequestVpnPermission(val intent: Intent, val pendingTunnelId: Long, val launchGameAfter: Boolean = false) : UiEvent
    data class ExportTunnelFile(val suggestedFileName: String, val content: String) : UiEvent
    data class LaunchGame(val packageName: String) : UiEvent
}

data class AppUiState(
    val tunnels: List<TunnelEntity> = emptyList(),
    val runtime: TunnelRuntimeState = TunnelRuntimeState(),
    val telemetry: NetworkTelemetryState = NetworkTelemetryState(),
    val preferences: UserPreferences = UserPreferences(),
    val selectedTunnelId: Long? = null
) {
    val activeOrSelectedTunnel: TunnelEntity?
        get() = tunnels.firstOrNull { it.id == runtime.activeTunnelId }
            ?: tunnels.firstOrNull { it.id == selectedTunnelId }
            ?: tunnels.firstOrNull { it.id == preferences.lastActiveTunnelId }
            ?: tunnels.firstOrNull()
}

class MainViewModel(
    private val tunnelRepository: TunnelRepository,
    private val preferencesRepository: PreferencesRepository,
    private val wireGuardManager: WireGuardManager,
    private val telemetryEngine: NetworkTelemetryEngine,
    private val gamingNotificationHelper: GamingNotificationHelper
) : ViewModel() {

    private val _selectedTunnelId = MutableStateFlow<Long?>(null)
    private val _pendingConnectTunnelId = MutableStateFlow<Long?>(null)
    private val _pendingLaunchGame = MutableStateFlow(false)
    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    val uiState: StateFlow<AppUiState> = combine(
        tunnelRepository.allTunnels,
        wireGuardManager.runtimeState,
        telemetryEngine.state,
        preferencesRepository.preferences,
        _selectedTunnelId
    ) { tunnels, runtime, telemetry, prefs, selectedId ->
        AppUiState(
            tunnels = tunnels,
            runtime = runtime,
            telemetry = telemetry,
            preferences = prefs,
            selectedTunnelId = selectedId
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppUiState()
    )

    val logs: StateFlow<List<LogEntry>> = wireGuardManager.logs

    init {
        telemetryEngine.startProbing()
        // Keep ongoing gaming status notification synced with real measured telemetry while connected
        viewModelScope.launch {
            combine(
                wireGuardManager.runtimeState,
                telemetryEngine.state,
                preferencesRepository.preferences
            ) { rt, tel, prefs -> Triple(rt, tel, prefs) }
                .collect { (rt, tel, prefs) ->
                    if (rt.phase == ConnectionPhase.CONNECTED && prefs.stabilityNotificationEnabled) {
                        gamingNotificationHelper.updateStatus(
                            tunnelName = rt.activeTunnelName ?: "WireGuard",
                            pingMs = tel.currentPingMs ?: tel.averagePingMs,
                            jitterMs = tel.jitterMs,
                            lossPercent = tel.packetLossPercent,
                            stability = tel.stabilityLevel
                        )
                    } else {
                        gamingNotificationHelper.cancel()
                    }
                }
        }
        // Automatically update probe host when preferences or active tunnel change
        viewModelScope.launch {
            combine(
                preferencesRepository.preferences,
                wireGuardManager.runtimeState,
                tunnelRepository.allTunnels
            ) { prefs, rt, tunnels -> Triple(prefs, rt, tunnels) }
                .collect { (prefs, rt, tunnels) ->
                    val customHost = prefs.probeHost.trim()
                    if (customHost.isNotEmpty()) {
                        telemetryEngine.configureProbeTarget(customHost, prefs.probePort)
                    } else {
                        val active = tunnels.firstOrNull { it.id == rt.activeTunnelId }
                        val endpointHost = active?.let { WgConfigHelper.extractEndpointHost(it.endpointSummary) }
                        val dnsFirst = prefs.effectiveSessionDnsOverride?.substringBefore(",")?.trim()
                        val target = dnsFirst ?: endpointHost ?: "1.1.1.1"
                        telemetryEngine.configureProbeTarget(target, 443)
                    }
                }
        }
    }

    fun selectTunnel(id: Long) {
        _selectedTunnelId.value = id
    }

    fun refreshEnvironment() {
        wireGuardManager.refreshEnvironmentInfo()
        telemetryEngine.refreshNetworkEnvironment()
    }

    fun decryptConfig(entity: TunnelEntity): Result<String> = tunnelRepository.decryptConfig(entity)

    fun toggleTunnel(entity: TunnelEntity) {
        val current = uiState.value.runtime
        if (current.activeTunnelId == entity.id &&
            (current.phase == ConnectionPhase.CONNECTED || current.phase == ConnectionPhase.CONNECTING)
        ) {
            disconnectActiveTunnel()
        } else {
            connectTunnel(entity, launchGameAfter = false)
        }
    }

    fun connectTunnel(entity: TunnelEntity, launchGameAfter: Boolean = false) {
        val vpnIntent = wireGuardManager.prepareVpnIntent()
        if (vpnIntent != null) {
            _pendingConnectTunnelId.value = entity.id
            _pendingLaunchGame.value = launchGameAfter
            wireGuardManager.addLog(
                LogSeverity.INFO,
                LogCategory.PERMISSION,
                "Requesting Android VPN permission for '${entity.name}'."
            )
            _events.tryEmit(UiEvent.RequestVpnPermission(vpnIntent, entity.id, launchGameAfter))
            return
        }
        startTunnelWithComparison(entity, launchGameAfter)
    }

    private fun startTunnelWithComparison(entity: TunnelEntity, launchGameAfter: Boolean) {
        val prefs = uiState.value.preferences
        viewModelScope.launch {
            _selectedTunnelId.value = entity.id
            // Capture genuine pre-VPN baseline snapshot if currently disconnected
            if (uiState.value.runtime.phase == ConnectionPhase.DISCONNECTED) {
                telemetryEngine.captureSnapshot("Pre-VPN Baseline", isVpnSnapshot = false)
            }
            val result = wireGuardManager.connect(
                entity = entity,
                dnsOverrideServers = prefs.effectiveSessionDnsOverride,
                routingMode = prefs.routingMode,
                targetGamePackage = prefs.selectedGamePackage
            )
            result.onSuccess {
                telemetryEngine.refreshNetworkEnvironment()
                if (launchGameAfter && prefs.selectedGamePackage.isNotBlank()) {
                    _events.tryEmit(UiEvent.LaunchGame(prefs.selectedGamePackage))
                }
                // Wait briefly for WireGuard handshake & route settlement before capturing VPN snapshot
                delay(2200L)
                if (uiState.value.runtime.phase == ConnectionPhase.CONNECTED) {
                    telemetryEngine.captureSnapshot("Active VPN", isVpnSnapshot = true)
                }
            }.onFailure { err ->
                _events.tryEmit(UiEvent.ShowMessage(err.message ?: "Failed to start tunnel.", isError = true))
            }
        }
    }

    fun onVpnPermissionResult(granted: Boolean) {
        val pendingId = _pendingConnectTunnelId.value
        val launchAfter = _pendingLaunchGame.value
        _pendingConnectTunnelId.value = null
        _pendingLaunchGame.value = false
        wireGuardManager.refreshEnvironmentInfo()
        if (!granted) {
            wireGuardManager.reportPermissionDenied()
            _events.tryEmit(UiEvent.ShowMessage("VPN permission denied.", isError = true))
            return
        }
        wireGuardManager.addLog(LogSeverity.INFO, LogCategory.PERMISSION, "Android VPN permission granted.")
        if (pendingId != null) {
            viewModelScope.launch {
                val entity = tunnelRepository.getTunnelById(pendingId)
                if (entity != null) {
                    startTunnelWithComparison(entity, launchAfter)
                }
            }
        }
    }

    fun disconnectActiveTunnel() {
        viewModelScope.launch {
            val result = wireGuardManager.disconnect()
            telemetryEngine.refreshNetworkEnvironment()
            gamingNotificationHelper.cancel()
            result.onFailure { err ->
                _events.tryEmit(UiEvent.ShowMessage(err.message ?: "Error disconnecting.", isError = true))
            }
        }
    }

    fun captureCurrentSnapshot() {
        viewModelScope.launch {
            val isVpn = uiState.value.runtime.phase == ConnectionPhase.CONNECTED
            telemetryEngine.captureSnapshot(
                label = if (isVpn) "Active VPN" else "Pre-VPN Baseline",
                isVpnSnapshot = isVpn
            )
            _events.tryEmit(UiEvent.ShowMessage("Captured ${if (isVpn) "VPN" else "baseline"} ping snapshot."))
        }
    }

    fun clearSnapshots() {
        telemetryEngine.clearSnapshots()
    }

    fun runSpeedTest() {
        telemetryEngine.runSpeedTest(uiState.value.preferences.speedTestSizeMb)
    }

    fun cancelSpeedTest() {
        telemetryEngine.cancelSpeedTest()
    }

    fun clearRuntimeError() = wireGuardManager.clearError()

    suspend fun saveTunnel(
        existingId: Long?,
        name: String,
        wgQuickConfig: String
    ): Result<TunnelEntity> {
        val result = tunnelRepository.saveTunnel(existingId, name, wgQuickConfig)
        result.onSuccess { saved ->
            _selectedTunnelId.value = saved.id
            wireGuardManager.addLog(
                LogSeverity.INFO,
                LogCategory.CONFIG,
                if (existingId != null && existingId > 0L) {
                    "Updated encrypted tunnel profile '${saved.name}'."
                } else {
                    "Saved encrypted tunnel profile '${saved.name}'."
                }
            )
            _events.tryEmit(UiEvent.ShowMessage("Saved '${saved.name}' (encrypted)."))
        }.onFailure { err ->
            wireGuardManager.addLog(
                LogSeverity.ERROR,
                LogCategory.CONFIG,
                "Validation failed for '$name': ${err.message}"
            )
        }
        return result
    }

    fun importTunnelText(suggestedName: String, rawText: String) {
        viewModelScope.launch {
            val sanitized = WgConfigHelper.sanitizeTunnelName(suggestedName)
                .ifBlank { "tunnel-${System.currentTimeMillis() % 10000}" }
            var finalName = sanitized
            var suffix = 2
            while (tunnelRepository.getTunnelByName(finalName) != null) {
                finalName = "${sanitized.take(26)}-$suffix"
                suffix++
            }
            val result = saveTunnel(null, finalName, rawText)
            result.onFailure { err ->
                _events.tryEmit(UiEvent.ShowMessage(err.message ?: "Invalid .conf file.", isError = true))
            }
        }
    }

    fun deleteTunnel(entity: TunnelEntity, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            if (uiState.value.runtime.activeTunnelId == entity.id) {
                wireGuardManager.disconnect()
            }
            tunnelRepository.deleteTunnel(entity.id)
            if (_selectedTunnelId.value == entity.id) _selectedTunnelId.value = null
            if (uiState.value.preferences.lastActiveTunnelId == entity.id) {
                preferencesRepository.setLastActiveTunnelId(null)
            }
            wireGuardManager.addLog(LogSeverity.INFO, LogCategory.CONFIG, "Deleted tunnel '${entity.name}'.")
            _events.tryEmit(UiEvent.ShowMessage("Deleted '${entity.name}'."))
            onDeleted()
        }
    }

    fun requestExportTunnel(entity: TunnelEntity) {
        val plain = tunnelRepository.decryptConfig(entity).getOrElse {
            _events.tryEmit(UiEvent.ShowMessage("Failed to decrypt tunnel for export.", isError = true))
            return
        }
        val safeName = entity.name.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "tunnel" }
        _events.tryEmit(UiEvent.ExportTunnelFile("$safeName.conf", plain))
    }

    fun logInfo(category: LogCategory, message: String) {
        wireGuardManager.addLog(LogSeverity.INFO, category, message)
    }

    fun clearLogs() = wireGuardManager.clearLogs()

    fun formatLogsForClipboard(): String = wireGuardManager.formatLogsAsText()

    fun setThemeMode(mode: ThemeMode) { viewModelScope.launch { preferencesRepository.setThemeMode(mode) } }
    fun setRedactKeysInUi(redact: Boolean) { viewModelScope.launch { preferencesRepository.setRedactKeysInUi(redact) } }
    fun setAutoResumeAlwaysOn(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setAutoResumeAlwaysOn(enabled) } }
    fun setDefaultDns(dns: String) { viewModelScope.launch { preferencesRepository.setDefaultDns(dns) } }
    fun setDefaultMtu(mtu: Int) { viewModelScope.launch { preferencesRepository.setDefaultMtu(mtu) } }
    fun setSelectedGame(game: GamePackageInfo) {
        viewModelScope.launch {
            preferencesRepository.setSelectedGamePackage(game.packageName)
            wireGuardManager.addLog(LogSeverity.INFO, LogCategory.SYSTEM, "Selected target game: ${game.label} (${game.packageName})")
        }
    }
    fun setRoutingMode(mode: RoutingMode) { viewModelScope.launch { preferencesRepository.setRoutingMode(mode) } }
    fun setDnsPreset(preset: DnsPreset) { viewModelScope.launch { preferencesRepository.setDnsPreset(preset) } }
    fun setCustomDnsOverride(dns: String) { viewModelScope.launch { preferencesRepository.setCustomDnsOverride(dns) } }
    fun setProbeTarget(host: String, port: Int) { viewModelScope.launch { preferencesRepository.setProbeTarget(host, port) } }
    fun setSpeedTestSizeMb(mb: Int) { viewModelScope.launch { preferencesRepository.setSpeedTestSizeMb(mb) } }
    fun setStabilityNotificationEnabled(enabled: Boolean) { viewModelScope.launch { preferencesRepository.setStabilityNotificationEnabled(enabled) } }

    class Factory(
        private val tunnelRepository: TunnelRepository,
        private val preferencesRepository: PreferencesRepository,
        private val wireGuardManager: WireGuardManager,
        private val telemetryEngine: NetworkTelemetryEngine,
        private val gamingNotificationHelper: GamingNotificationHelper
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return MainViewModel(
                tunnelRepository = tunnelRepository,
                preferencesRepository = preferencesRepository,
                wireGuardManager = wireGuardManager,
                telemetryEngine = telemetryEngine,
                gamingNotificationHelper = gamingNotificationHelper
            ) as T
        }
    }
}

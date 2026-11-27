package com.netpulse.app.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.netpulse.app.data.ChinaCityCatalog
import com.netpulse.app.data.ChinaMapRepository
import com.netpulse.app.data.PreferencesRepository
import com.netpulse.app.diagnostics.BaselineComparisonResult
import com.netpulse.app.diagnostics.BaselineSnapshot
import com.netpulse.app.diagnostics.DiagnosticAnalyzer
import com.netpulse.app.diagnostics.DiagnosticProgressUpdate
import com.netpulse.app.diagnostics.DiagnosticStage
import com.netpulse.app.diagnostics.FullDiagnosticReport
import com.netpulse.app.diagnostics.HomeNetworkDiagnosticEngine
import com.netpulse.app.diagnostics.NetworkTopologyOption
import com.netpulse.app.diagnostics.RouterBrandOption
import com.netpulse.app.model.ChinaMapData
import com.netpulse.app.model.DnsProbeMetrics
import com.netpulse.app.model.DnsProbeProtocol
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.GeoPoint
import com.netpulse.app.model.MapRouteArc
import com.netpulse.app.model.NetworkEnvironment
import com.netpulse.app.model.OptimizationResult
import com.netpulse.app.model.ProbeQuality
import com.netpulse.app.model.RouteKind
import com.netpulse.app.model.ServiceProbeMetrics
import com.netpulse.app.model.ServiceTarget
import com.netpulse.app.model.VpnTunnelState
import com.netpulse.app.network.DnsProbeEngine
import com.netpulse.app.network.NetworkEnvironmentDetector
import com.netpulse.app.network.NetworkOptimizer
import com.netpulse.app.network.ServiceProbeEngine
import com.netpulse.app.vpn.DnsTunnelVpnService
import com.netpulse.app.vpn.VpnTunnelRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

enum class DeckTab(val label: String) {
    OVERVIEW("总览路径"),
    DNS_MATRIX("DNS 矩阵"),
    SERVICES("应用探测"),
    DIAGNOSTICS("深度诊断")
}

enum class MapCameraMode {
    ROUTE_FOCUS,
    NATIONAL_VIEW
}

data class NetPulseUiState(
    val mapData: ChinaMapData? = null,
    val environment: NetworkEnvironment = NetworkEnvironment(),
    val vpnState: VpnTunnelState = VpnTunnelState(),
    val dnsServers: List<DnsServerConfig> = ChinaCityCatalog.defaultDnsServers,
    val dnsMetrics: Map<String, DnsProbeMetrics> = emptyMap(),
    val serviceTargets: List<ServiceTarget> = ChinaCityCatalog.defaultServiceTargets,
    val serviceMetrics: Map<String, ServiceProbeMetrics> = emptyMap(),
    val activeTab: DeckTab = DeckTab.OVERVIEW,
    val highlightedArcId: String? = null,
    val showDnsArcsOnMap: Boolean = true,
    val showServiceArcsOnMap: Boolean = true,
    val mapCameraMode: MapCameraMode = MapCameraMode.ROUTE_FOCUS,
    val isMonitoringActive: Boolean = true,
    val probeIntervalSeconds: Int = 5,
    val probeProtocol: DnsProbeProtocol = DnsProbeProtocol.AUTO,
    val isOptimizing: Boolean = false,
    val lastOptimization: OptimizationResult? = null,
    // Deep Wi-Fi & Home Network Diagnostics state
    val isDiagnosticRunning: Boolean = false,
    val diagnosticProgress: DiagnosticProgressUpdate = DiagnosticProgressUpdate(
        DiagnosticStage.IDLE,
        "按严格顺序检测代理环境 -> Wi-Fi 射频 -> 空闲逐跳 -> DNS -> 满载缓冲膨胀",
        0f
    ),
    val latestDiagnosticReport: FullDiagnosticReport? = null,
    val savedBaseline: BaselineSnapshot? = null,
    val baselineComparison: BaselineComparisonResult? = null,
    val selectedTopology: NetworkTopologyOption = NetworkTopologyOption.SINGLE_ROUTER,
    val selectedRouterBrand: RouterBrandOption = RouterBrandOption.XIAOMI,
    val statusBannerMessage: String? = null
) {
    fun buildMapArcs(): List<MapRouteArc> {
        val arcs = mutableListOf<MapRouteArc>()
        val originPt = environment.location
        val originCity = environment.city

        // 1. Primary active DNS hop (e.g. 上海 -> 杭州 阿里DNS)
        val activeDnsServer = dnsServers.firstOrNull {
            (vpnState.isActive && it.id == vpnState.activeServerId) ||
                (!vpnState.isActive && it.primaryIp == environment.activeDnsIp)
        }
        val activeMetrics = activeDnsServer?.let { dnsMetrics[it.id] }
        val activeTargetLoc = activeDnsServer?.location ?: environment.activeDnsLocation
        val activeTargetCity = activeDnsServer?.city ?: environment.activeDnsCity
        val activeTargetProv = activeDnsServer?.provinceId ?: environment.activeDnsProvinceId
        val activeLabel = activeDnsServer?.name ?: environment.activeDnsName
        val activeLatency = activeMetrics?.latestLatencyMs ?: activeMetrics?.avgLatencyMs ?: vpnState.lastForwardLatencyMs

        arcs.add(
            MapRouteArc(
                id = "active_dns",
                label = activeLabel,
                fromCity = originCity,
                fromPoint = originPt,
                toCity = activeTargetCity,
                toPoint = activeTargetLoc,
                toProvinceId = activeTargetProv,
                latencyMs = activeLatency,
                quality = activeMetrics?.quality ?: if (environment.isConnected) ProbeQuality.EXCELLENT else ProbeQuality.OFFLINE,
                isPrimary = true,
                isHighlighted = highlightedArcId == null || highlightedArcId == "active_dns",
                routeKind = RouteKind.ACTIVE_DNS
            )
        )

        // 2. Probed DNS servers (show top distinct cities or highlighted server)
        if (showDnsArcsOnMap) {
            for (srv in dnsServers) {
                if (srv.id == activeDnsServer?.id) continue
                val m = dnsMetrics[srv.id]
                val arcId = "dns_${srv.id}"
                arcs.add(
                    MapRouteArc(
                        id = arcId,
                        label = srv.name,
                        fromCity = originCity,
                        fromPoint = originPt,
                        toCity = srv.city,
                        toPoint = srv.location,
                        toProvinceId = srv.provinceId,
                        latencyMs = m?.latestLatencyMs ?: m?.avgLatencyMs,
                        quality = m?.quality ?: ProbeQuality.GOOD,
                        isPrimary = false,
                        isHighlighted = highlightedArcId == arcId,
                        routeKind = RouteKind.DNS
                    )
                )
            }
        }

        // 3. Popular App Services (B站, 小红书, 抖音, 微信, 淘宝...)
        if (showServiceArcsOnMap) {
            for (svc in serviceTargets) {
                val m = serviceMetrics[svc.id]
                val arcId = "svc_${svc.id}"
                arcs.add(
                    MapRouteArc(
                        id = arcId,
                        label = svc.shortName,
                        fromCity = originCity,
                        fromPoint = originPt,
                        toCity = m?.edgeCity?.ifBlank { svc.defaultCity } ?: svc.defaultCity,
                        toPoint = m?.edgeLocation ?: svc.defaultLocation,
                        toProvinceId = m?.edgeProvinceId?.ifBlank { svc.defaultProvinceId } ?: svc.defaultProvinceId,
                        latencyMs = m?.totalLatencyMs,
                        quality = m?.quality ?: ProbeQuality.GOOD,
                        isPrimary = false,
                        isHighlighted = highlightedArcId == arcId,
                        routeKind = RouteKind.SERVICE
                    )
                )
            }
        }
        return arcs
    }
}

sealed interface UiOneShotEvent {
    data class RequestVpnConsent(val intent: Intent, val targetServer: DnsServerConfig) : UiOneShotEvent
    data class Toast(val message: String) : UiOneShotEvent
    data object RequestLocationPermissionForWifiScan : UiOneShotEvent
}

class NetPulseViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val mapRepo = ChinaMapRepository(appContext)
    private val prefsRepo = PreferencesRepository(appContext)
    private val envDetector = NetworkEnvironmentDetector(appContext)
    private val dnsProbeEngine = DnsProbeEngine()
    private val serviceProbeEngine = ServiceProbeEngine(envDetector, dnsProbeEngine)
    private val optimizer = NetworkOptimizer(dnsProbeEngine)
    private val diagnosticEngine = HomeNetworkDiagnosticEngine(appContext, envDetector, dnsProbeEngine)

    private val _uiState = MutableStateFlow(
        NetPulseUiState(
            dnsServers = ChinaCityCatalog.defaultDnsServers + prefsRepo.getCustomDnsServers(),
            probeIntervalSeconds = prefsRepo.getProbeIntervalSeconds(),
            probeProtocol = prefsRepo.getProbeProtocol(),
            savedBaseline = DiagnosticAnalyzer.loadBaseline(appContext)
        )
    )
    val uiState: StateFlow<NetPulseUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiOneShotEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiOneShotEvent> = _events.asSharedFlow()

    private var pendingVpnServer: DnsServerConfig? = null
    private var monitorJob: Job? = null
    private var diagnosticJob: Job? = null
    private var observedNetworkSwitches = 0

    init {
        viewModelScope.launch {
            val map = runCatching { mapRepo.loadMapData() }.getOrNull()
            _uiState.update { it.copy(mapData = map) }
        }

        viewModelScope.launch {
            VpnTunnelRegistry.state.collect { vpn ->
                _uiState.update { it.copy(vpnState = vpn) }
                refreshEnvironment(forceGeo = false)
            }
        }

        viewModelScope.launch {
            envDetector.observeNetworkChanges().collect {
                observedNetworkSwitches++
                refreshEnvironment(forceGeo = true)
            }
        }

        refreshEnvironment(forceGeo = true)
        startContinuousMonitoring()
    }

    fun selectTab(tab: DeckTab) {
        _uiState.update { it.copy(activeTab = tab) }
    }

    fun toggleCameraMode() {
        _uiState.update {
            val next = if (it.mapCameraMode == MapCameraMode.ROUTE_FOCUS) {
                MapCameraMode.NATIONAL_VIEW
            } else {
                MapCameraMode.ROUTE_FOCUS
            }
            it.copy(mapCameraMode = next)
        }
    }

    fun toggleShowDnsArcs() {
        _uiState.update { it.copy(showDnsArcsOnMap = !it.showDnsArcsOnMap) }
    }

    fun toggleShowServiceArcs() {
        _uiState.update { it.copy(showServiceArcsOnMap = !it.showServiceArcsOnMap) }
    }

    fun highlightArc(arcId: String?) {
        _uiState.update {
            val next = if (it.highlightedArcId == arcId) null else arcId
            it.copy(highlightedArcId = next)
        }
    }

    fun toggleMonitoring() {
        val next = !_uiState.value.isMonitoringActive
        _uiState.update { it.copy(isMonitoringActive = next) }
        if (next) startContinuousMonitoring() else monitorJob?.cancel()
    }

    fun setProbeInterval(seconds: Int) {
        prefsRepo.setProbeIntervalSeconds(seconds)
        _uiState.update { it.copy(probeIntervalSeconds = seconds) }
    }

    fun setProbeProtocol(protocol: DnsProbeProtocol) {
        prefsRepo.setProbeProtocol(protocol)
        _uiState.update { it.copy(probeProtocol = protocol) }
    }

    fun refreshEnvironment(forceGeo: Boolean = true) {
        viewModelScope.launch {
            val env = envDetector.detectEnvironment(_uiState.value.vpnState, forceGeoRefresh = forceGeo)
            _uiState.update { state ->
                val servers = mergeDetectedSystemDns(state.dnsServers, env)
                state.copy(environment = env, dnsServers = servers)
            }
        }
    }

    private fun mergeDetectedSystemDns(
        current: List<DnsServerConfig>,
        env: NetworkEnvironment
    ): List<DnsServerConfig> {
        val base = current.filterNot { it.isSystemDetected }
        val sysIp = env.systemDnsServers.firstOrNull { it.count { c -> c == '.' } == 3 } ?: return base
        val alreadyExists = base.any { it.primaryIp == sysIp || it.secondaryIp == sysIp }
        if (alreadyExists) return base

        val known = ChinaCityCatalog.matchKnownDnsByIp(sysIp)
        val sysServer = known ?: DnsServerConfig(
            id = "sys_detected_dns",
            name = if (ChinaCityCatalog.isPrivateIpv4(sysIp)) "当前路由器网关 DNS" else "运营商默认 DNS",
            provider = env.isp.ifBlank { "当前网络" },
            primaryIp = sysIp,
            city = env.city,
            provinceId = env.provinceId,
            location = env.location,
            tags = listOf("系统当前"),
            isSystemDetected = true
        )
        return listOf(sysServer) + base
    }

    private fun startContinuousMonitoring() {
        monitorJob?.cancel()
        monitorJob = viewModelScope.launch {
            var tick = 0
            while (isActive && _uiState.value.isMonitoringActive) {
                // Pause background continuous probes while the strictly-sequential Deep Diagnostic runs!
                if (!_uiState.value.isDiagnosticRunning) {
                    runDnsProbeRound()
                    // Probe popular app services on first tick and every 2nd tick to stay snappy & gentle
                    if (tick % 2 == 0) {
                        runServiceProbeRound()
                    }
                    tick++
                }
                delay(_uiState.value.probeIntervalSeconds * 1000L)
            }
        }
    }

    fun triggerImmediateProbe() {
        if (_uiState.value.isDiagnosticRunning) {
            _events.tryEmit(UiOneShotEvent.Toast("深度诊断运行中，请等待本轮测速完成后再手动刷新"))
            return
        }
        viewModelScope.launch {
            refreshEnvironment(forceGeo = true)
            runDnsProbeRound()
            runServiceProbeRound()
        }
    }

    private suspend fun runDnsProbeRound() {
        val state = _uiState.value
        val servers = state.dnsServers
        val protocol = state.probeProtocol

        val results = coroutineScope {
            servers.map { srv ->
                async(Dispatchers.IO) {
                    srv.id to dnsProbeEngine.probeServer(srv, protocol)
                }
            }.awaitAll()
        }
        val now = System.currentTimeMillis()
        _uiState.update { s ->
            val map = s.dnsMetrics.toMutableMap()
            for ((id, res) in results) {
                map[id] = DnsProbeEngine.updateMetrics(map[id], id, res, now)
            }
            s.copy(dnsMetrics = map)
        }
    }

    private suspend fun runServiceProbeRound() {
        val state = _uiState.value
        val targets = state.serviceTargets
        val activeIp = state.environment.activeDnsIp.takeIf { it.isNotBlank() }

        val results = coroutineScope {
            targets.map { svc ->
                async(Dispatchers.IO) {
                    svc.id to serviceProbeEngine.probeService(svc, activeIp, state.serviceMetrics[svc.id])
                }
            }.awaitAll()
        }
        _uiState.update { s ->
            val map = s.serviceMetrics.toMutableMap()
            for ((id, metrics) in results) {
                map[id] = metrics
            }
            s.copy(serviceMetrics = map)
        }
    }

    /** One-Click Optimize: burst-probes all DNS against B站/小红书/抖音 and switches to #1 */
    fun runOneClickOptimize() {
        if (_uiState.value.isOptimizing) return
        viewModelScope.launch {
            _uiState.update { it.copy(isOptimizing = true, statusBannerMessage = "正在对所有 DNS 执行多轮极速优选...") }
            val (result, updatedMetrics) = optimizer.findOptimalDns(
                servers = _uiState.value.dnsServers,
                existingMetrics = _uiState.value.dnsMetrics,
                env = _uiState.value.environment,
                protocol = _uiState.value.probeProtocol
            )
            _uiState.update {
                it.copy(
                    isOptimizing = false,
                    dnsMetrics = updatedMetrics,
                    lastOptimization = result,
                    statusBannerMessage = result?.let { r -> "已锁定最优节点：${r.recommendedServer.name} (${r.recommendedLatencyMs ?: "--"}ms)" }
                )
            }
            if (result != null) {
                switchToDnsServer(result.recommendedServer)
            } else {
                _events.tryEmit(UiOneShotEvent.Toast("未检测到可用 DNS 服务器，请检查网络连接"))
            }
        }
    }

    fun switchToDnsServer(server: DnsServerConfig) {
        val prepareIntent = VpnService.prepare(appContext)
        if (prepareIntent != null) {
            pendingVpnServer = server
            _events.tryEmit(UiOneShotEvent.RequestVpnConsent(prepareIntent, server))
        } else {
            startDnsTunnelService(server)
        }
    }

    fun onVpnConsentResult(granted: Boolean) {
        val target = pendingVpnServer
        pendingVpnServer = null
        if (granted && target != null) {
            startDnsTunnelService(target)
        } else {
            _events.tryEmit(UiOneShotEvent.Toast("未授予本地 VPN 隧道权限，无法接管 DNS（可使用下方私人 DNS 方案）"))
        }
    }

    private fun startDnsTunnelService(server: DnsServerConfig) {
        val intent = DnsTunnelVpnService.startIntent(appContext, server)
        appContext.startForegroundService(intent)
        _uiState.update {
            it.copy(
                highlightedArcId = "active_dns",
                statusBannerMessage = "已一键切换至 ${server.name} (${server.primaryIp} · ${server.city})"
            )
        }
        _events.tryEmit(UiOneShotEvent.Toast("已切换至 ${server.name} (${server.city})"))
    }

    fun disconnectDnsTunnel() {
        appContext.startService(DnsTunnelVpnService.stopIntent(appContext))
        _uiState.update { it.copy(statusBannerMessage = "已恢复系统默认 DNS 路由") }
        _events.tryEmit(UiOneShotEvent.Toast("已恢复系统默认 DNS"))
    }

    fun addCustomDns(name: String, primaryIp: String, dohUrl: String, cityName: String) {
        val trimmedIp = primaryIp.trim()
        if (!Regex("^(\\d{1,3}\\.){3}\\d{1,3}$").matches(trimmedIp)) {
            _events.tryEmit(UiOneShotEvent.Toast("请输入有效的 IPv4 地址，例如 223.5.5.5"))
            return
        }
        val cityNode = ChinaCityCatalog.resolveCity(cityName) ?: ChinaCityCatalog.cities.first { it.name == "上海" }
        val newServer = DnsServerConfig(
            id = "custom_${UUID.randomUUID().toString().take(6)}",
            name = name.trim().ifBlank { "自定义 DNS ($trimmedIp)" },
            provider = "自定义",
            primaryIp = trimmedIp,
            dohUrl = dohUrl.trim(),
            city = cityNode.name,
            provinceId = cityNode.provinceId,
            location = cityNode.location,
            tags = listOf("自定义"),
            isCustom = true
        )
        _uiState.update { state ->
            val updated = state.dnsServers + newServer
            prefsRepo.saveCustomDnsServers(updated)
            state.copy(dnsServers = updated)
        }
        _events.tryEmit(UiOneShotEvent.Toast("已添加 ${newServer.name}"))
    }

    fun removeCustomDns(serverId: String) {
        _uiState.update { state ->
            val updated = state.dnsServers.filterNot { it.id == serverId && it.isCustom }
            prefsRepo.saveCustomDnsServers(updated)
            state.copy(dnsServers = updated)
        }
    }

    fun copyDotAndOpenSystemSettings(dotHost: String) {
        val host = dotHost.ifBlank { "dns.alidns.com" }
        val clipboard = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("Private DNS", host))
        _events.tryEmit(UiOneShotEvent.Toast("已复制 DoT 地址 $host，请在系统「私人 DNS」中粘贴保存"))
        runCatching {
            val intent = Intent(Settings.ACTION_WIRELESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }
    }

    // ==================== Deep Wi-Fi & Home Network Diagnostics ====================

    fun startDeepHomeNetworkDiagnostic(isRetestComparison: Boolean = false) {
        if (_uiState.value.isDiagnosticRunning) return
        val baselineToCompare = if (isRetestComparison) _uiState.value.savedBaseline else null
        val lockedIp = baselineToCompare?.primaryTargetIp

        diagnosticJob?.cancel()
        diagnosticJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isDiagnosticRunning = true,
                    activeTab = DeckTab.DIAGNOSTICS,
                    diagnosticProgress = DiagnosticProgressUpdate(
                        DiagnosticStage.STAGE_0_PROXY,
                        "已暂停背景探针避免污染空闲基准，启动严格顺序诊断...",
                        0.05f
                    )
                )
            }

            try {
                val report = diagnosticEngine.runFullDiagnostic(
                    vpnState = _uiState.value.vpnState,
                    lockedPublicIp = lockedIp,
                    observedRoamingEvents = observedNetworkSwitches,
                    onProgress = { progress ->
                        _uiState.update { it.copy(diagnosticProgress = progress) }
                    }
                )

                val currentSnap = DiagnosticAnalyzer.toSnapshot(report)
                val existingBaseline = _uiState.value.savedBaseline
                val comparison = if (isRetestComparison && existingBaseline != null) {
                    DiagnosticAnalyzer.compareBaselines(existingBaseline, currentSnap)
                } else null

                // Auto-save first run as Baseline if none exists yet
                val newBaseline = if (existingBaseline == null) {
                    DiagnosticAnalyzer.saveBaseline(appContext, currentSnap)
                    currentSnap
                } else {
                    existingBaseline
                }

                _uiState.update {
                    it.copy(
                        isDiagnosticRunning = false,
                        latestDiagnosticReport = report,
                        savedBaseline = newBaseline,
                        baselineComparison = comparison,
                        diagnosticProgress = DiagnosticProgressUpdate(
                            DiagnosticStage.COMPLETED,
                            "4 阶段诊断完成 · ${report.proxyReport.proxyMode.shortLabel} · 缓冲膨胀 ${report.throughputReport.grade.grade}",
                            1f
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isDiagnosticRunning = false,
                        diagnosticProgress = DiagnosticProgressUpdate(
                            DiagnosticStage.IDLE,
                            "诊断中断：${e.message ?: "请检查网络连接后重试"}",
                            0f
                        )
                    )
                }
            }
        }
    }

    fun lockCurrentReportAsBaseline() {
        val report = _uiState.value.latestDiagnosticReport ?: return
        val snap = DiagnosticAnalyzer.toSnapshot(report)
        DiagnosticAnalyzer.saveBaseline(appContext, snap)
        _uiState.update { it.copy(savedBaseline = snap, baselineComparison = null) }
        _events.tryEmit(UiOneShotEvent.Toast("已将本次诊断锁定为「优化前基准」，优化后点击复测即可生成前后对比表"))
    }

    fun clearSavedBaseline() {
        DiagnosticAnalyzer.clearBaseline(appContext)
        _uiState.update { it.copy(savedBaseline = null, baselineComparison = null) }
    }

    fun selectTopology(topology: NetworkTopologyOption) {
        _uiState.update { it.copy(selectedTopology = topology) }
    }

    fun selectRouterBrand(brand: RouterBrandOption) {
        _uiState.update { it.copy(selectedRouterBrand = brand) }
    }

    fun requestWifiScanPermission() {
        _events.tryEmit(UiOneShotEvent.RequestLocationPermissionForWifiScan)
    }

    fun dismissBanner() {
        _uiState.update { it.copy(statusBannerMessage = null) }
    }
}

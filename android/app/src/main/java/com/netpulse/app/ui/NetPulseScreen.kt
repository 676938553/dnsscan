package com.netpulse.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.netpulse.app.data.ChinaCityCatalog
import com.netpulse.app.model.DnsProbeMetrics
import com.netpulse.app.model.DnsProbeProtocol
import com.netpulse.app.model.DnsServerConfig
import com.netpulse.app.model.NetworkEnvironment
import com.netpulse.app.model.ProbeQuality
import com.netpulse.app.model.ServiceProbeMetrics
import com.netpulse.app.model.ServiceTarget
import com.netpulse.app.ui.components.ChinaNetworkMapCanvas
import com.netpulse.app.ui.components.DeepDiagnosticsPanel
import com.netpulse.app.ui.components.GlassPanel
import com.netpulse.app.ui.components.NeonSparklineChart
import com.netpulse.app.ui.components.OneClickOptimizeButton
import com.netpulse.app.ui.components.PulsingStatusDot
import com.netpulse.app.ui.components.StatusPillBadge
import com.netpulse.app.ui.theme.NetPulseColors
import com.netpulse.app.ui.theme.qualityColor

@Composable
fun NetPulseScreen(viewModel: NetPulseViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val arcs = remember(
        state.environment,
        state.vpnState,
        state.dnsServers,
        state.dnsMetrics,
        state.serviceTargets,
        state.serviceMetrics,
        state.highlightedArcId,
        state.showDnsArcsOnMap,
        state.showServiceArcsOnMap
    ) { state.buildMapArcs() }

    // 3 Sheet Expansion Levels: 0 = Map Showcase (0.24), 1 = Balanced (0.54), 2 = Full Telemetry/Diagnostics (0.83)
    var sheetMode by remember { mutableIntStateOf(1) }
    var envExpanded by remember { mutableStateOf(false) }
    var showSettingsDialog by remember { mutableStateOf(false) }
    var showAddDnsDialog by remember { mutableStateOf(false) }

    val targetSheetFraction = when {
        state.activeTab == DeckTab.DIAGNOSTICS && sheetMode < 2 -> 0.78f
        sheetMode == 0 -> 0.23f
        sheetMode == 1 -> 0.54f
        else -> 0.83f
    }
    val sheetFraction by animateFloatAsState(
        targetValue = targetSheetFraction,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "sheetHeight"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(NetPulseColors.BgVoid)
    ) {
        // 1. FULL-BLEED ANIMATED CHINA VECTOR MAP BACKGROUND
        ChinaNetworkMapCanvas(
            mapData = state.mapData,
            environment = state.environment,
            arcs = arcs,
            cameraMode = state.mapCameraMode,
            bottomInsetFraction = sheetFraction,
            modifier = Modifier.fillMaxSize()
        )

        // Subtle top scrim for crisp HUD contrast
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .background(
                    Brush.verticalGradient(
                        listOf(NetPulseColors.BgVoid.copy(alpha = 0.86f), Color.Transparent)
                    )
                )
        )

        // 2. TOP FLOATING TELEMETRY HUD
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            TopTelemetryHudBar(
                env = state.environment,
                isTunnelActive = state.vpnState.isActive,
                isMonitoring = state.isMonitoringActive,
                cameraMode = state.mapCameraMode,
                envExpanded = envExpanded,
                onToggleEnvDetails = { envExpanded = !envExpanded },
                onToggleCamera = { viewModel.toggleCameraMode() },
                onRefresh = { viewModel.triggerImmediateProbe() },
                onOpenSettings = { showSettingsDialog = true }
            )

            AnimatedVisibility(
                visible = envExpanded,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                ExpandedNetworkInfoCard(
                    env = state.environment,
                    vpnQueries = state.vpnState.queriesHandled,
                    isTunnelActive = state.vpnState.isActive,
                    onCopyDot = { host -> viewModel.copyDotAndOpenSystemSettings(host) },
                    modifier = Modifier.padding(top = 8.dp)
                )
            }

            if (state.statusBannerMessage != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(NetPulseColors.Cyan.copy(alpha = 0.16f))
                        .border(1.dp, NetPulseColors.Cyan.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = state.statusBannerMessage.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = NetPulseColors.Cyan,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = null,
                        tint = NetPulseColors.Cyan,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { viewModel.dismissBanner() }
                    )
                }
            }
        }

        // 3. FLOATING GLASSMORPHIC TELEMETRY DECK (BOTTOM SHEET)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(sheetFraction)
                .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .background(NetPulseColors.GlassSurface)
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(NetPulseColors.Cyan.copy(alpha = 0.42f), NetPulseColors.GlassBorder.copy(alpha = 0.15f))
                    ),
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                )
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp)
        ) {
            // Drag/Expand Handle Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { sheetMode = (sheetMode + 1) % 3 }
                    .padding(top = 8.dp, bottom = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(NetPulseColors.GlassBorderBright)
                )
                Spacer(Modifier.width(8.dp))
                Icon(
                    imageVector = if (sheetMode == 2) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                    contentDescription = "调整面板高度",
                    tint = NetPulseColors.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = when (sheetMode) {
                        0 -> "展开面板"
                        1 -> "全屏检视"
                        else -> "收起看地图"
                    },
                    fontSize = 10.sp,
                    color = NetPulseColors.TextMuted
                )
            }

            // 4-Tab Cyber Segmented Bar
            DeckTabBar(
                activeTab = state.activeTab,
                isDiagnosticRunning = state.isDiagnosticRunning,
                onSelectTab = { tab ->
                    viewModel.selectTab(tab)
                    if (sheetMode == 0) sheetMode = 1
                }
            )

            Spacer(Modifier.height(10.dp))

            // Active Tab Body
            Box(modifier = Modifier.weight(1f)) {
                when (state.activeTab) {
                    DeckTab.OVERVIEW -> OverviewTabContent(
                        state = state,
                        onOptimize = { viewModel.runOneClickOptimize() },
                        onDisconnect = { viewModel.disconnectDnsTunnel() },
                        onToggleDnsLayer = { viewModel.toggleShowDnsArcs() },
                        onToggleServiceLayer = { viewModel.toggleShowServiceArcs() },
                        onToggleCamera = { viewModel.toggleCameraMode() },
                        onToggleMonitor = { viewModel.toggleMonitoring() },
                        onHighlightService = { svcId -> viewModel.highlightArc("svc_$svcId") },
                        onJumpToDiagnostics = {
                            viewModel.selectTab(DeckTab.DIAGNOSTICS)
                            sheetMode = 2
                        }
                    )

                    DeckTab.DNS_MATRIX -> DnsMatrixTabContent(
                        servers = state.dnsServers,
                        metrics = state.dnsMetrics,
                        activeDnsIp = state.environment.activeDnsIp,
                        activeVpnServerId = state.vpnState.activeServerId,
                        highlightedArcId = state.highlightedArcId,
                        onHighlight = { id -> viewModel.highlightArc("dns_$id") },
                        onSwitch = { srv -> viewModel.switchToDnsServer(srv) },
                        onRemoveCustom = { id -> viewModel.removeCustomDns(id) },
                        onAddCustomClick = { showAddDnsDialog = true },
                        onCopyDot = { dot -> viewModel.copyDotAndOpenSystemSettings(dot) }
                    )

                    DeckTab.SERVICES -> ServicesTabContent(
                        targets = state.serviceTargets,
                        metrics = state.serviceMetrics,
                        highlightedArcId = state.highlightedArcId,
                        onHighlight = { id -> viewModel.highlightArc("svc_$id") }
                    )

                    DeckTab.DIAGNOSTICS -> DeepDiagnosticsPanel(
                        isRunning = state.isDiagnosticRunning,
                        progress = state.diagnosticProgress,
                        report = state.latestDiagnosticReport,
                        savedBaseline = state.savedBaseline,
                        comparison = state.baselineComparison,
                        selectedTopology = state.selectedTopology,
                        selectedBrand = state.selectedRouterBrand,
                        onStartDiagnostic = { isRetest -> viewModel.startDeepHomeNetworkDiagnostic(isRetest) },
                        onLockBaseline = { viewModel.lockCurrentReportAsBaseline() },
                        onClearBaseline = { viewModel.clearSavedBaseline() },
                        onSelectTopology = { viewModel.selectTopology(it) },
                        onSelectBrand = { viewModel.selectRouterBrand(it) },
                        onRequestLocationPermission = { viewModel.requestWifiScanPermission() },
                        onQuickApplyFastestDns = { ip ->
                            val match = state.dnsServers.firstOrNull { it.primaryIp == ip }
                                ?: ChinaCityCatalog.matchKnownDnsByIp(ip)
                            if (match != null) viewModel.switchToDnsServer(match)
                        }
                    )
                }
            }
        }
    }

    if (showAddDnsDialog) {
        AddCustomDnsDialog(
            onDismiss = { showAddDnsDialog = false },
            onConfirm = { name, ip, doh, city ->
                viewModel.addCustomDns(name, ip, doh, city)
                showAddDnsDialog = false
            }
        )
    }

    if (showSettingsDialog) {
        ProbeSettingsDialog(
            intervalSec = state.probeIntervalSeconds,
            protocol = state.probeProtocol,
            isMonitoring = state.isMonitoringActive,
            onSelectInterval = { viewModel.setProbeInterval(it) },
            onSelectProtocol = { viewModel.setProbeProtocol(it) },
            onToggleMonitoring = { viewModel.toggleMonitoring() },
            onOpenPrivateDnsHelper = {
                showSettingsDialog = false
                viewModel.copyDotAndOpenSystemSettings("dns.alidns.com")
            },
            onDismiss = { showSettingsDialog = false }
        )
    }
}

@Composable
private fun TopTelemetryHudBar(
    env: NetworkEnvironment,
    isTunnelActive: Boolean,
    isMonitoring: Boolean,
    cameraMode: MapCameraMode,
    envExpanded: Boolean,
    onToggleEnvDetails: () -> Unit,
    onToggleCamera: () -> Unit,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NetPulseColors.GlassSurface)
            .border(1.dp, NetPulseColors.GlassBorderBright.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .clickable { onToggleEnvDetails() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PulsingStatusDot(
            color = when {
                !env.isConnected -> NetPulseColors.Coral
                isTunnelActive -> NetPulseColors.Emerald
                isMonitoring -> NetPulseColors.Cyan
                else -> NetPulseColors.Amber
            },
            size = 9.dp
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${env.city} · ${env.publicIp}",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = NetPulseColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = if (envExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = NetPulseColors.TextSecondary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = "${env.transportType.displayName} · ${env.isp} · DNS: ${env.activeDnsName}",
                fontSize = 11.sp,
                color = NetPulseColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onToggleCamera, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = if (cameraMode == MapCameraMode.ROUTE_FOCUS) Icons.Rounded.Public else Icons.Rounded.MyLocation,
                contentDescription = "切换视角",
                tint = NetPulseColors.Cyan,
                modifier = Modifier.size(19.dp)
            )
        }
        IconButton(onClick = onRefresh, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = "立即刷新",
                tint = NetPulseColors.TextPrimary,
                modifier = Modifier.size(19.dp)
            )
        }
        IconButton(onClick = onOpenSettings, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "探测设置",
                tint = NetPulseColors.TextSecondary,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun ExpandedNetworkInfoCard(
    env: NetworkEnvironment,
    vpnQueries: Long,
    isTunnelActive: Boolean,
    onCopyDot: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    GlassPanel(modifier = modifier, borderColor = NetPulseColors.Cyan.copy(alpha = 0.55f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("当前网络环境详单", style = MaterialTheme.typography.titleMedium, color = NetPulseColors.Cyan)
            StatusPillBadge(
                text = if (isTunnelActive) "已接管 $vpnQueries 次解析" else "系统直连",
                accent = if (isTunnelActive) NetPulseColors.Emerald else NetPulseColors.TextSecondary
            )
        }
        Spacer(Modifier.height(6.dp))
        InfoKvRow("公网出口 IP", "${env.publicIp} (${env.province} · ${env.city})")
        InfoKvRow("运营商 / 接入", "${env.isp} · ${env.transportType.displayName}${if (env.wifiSsid.isNotBlank()) " (${env.wifiSsid})" else ""}")
        InfoKvRow("内网 IPv4 / 接口", "${env.localIpv4}  (${env.interfaceName.ifBlank { "--" }})")
        if (env.localIpv6.isNotBlank()) {
            InfoKvRow("IPv6 地址", env.localIpv6)
        }
        InfoKvRow("生效 DNS 节点", "${env.activeDnsName} · ${env.activeDnsIp.ifBlank { "--" }} (${env.activeDnsCity})")
        InfoKvRow(
            "系统 DNS 列表",
            env.systemDnsServers.joinToString(", ").ifBlank { "--" }
        )
        InfoKvRow(
            "系统私人 DNS (DoT)",
            if (env.isPrivateDnsActive) env.privateDnsHost.ifBlank { "自动" } else "未开启"
        )
        if (env.wifiRssiDbm != null || env.linkSpeedMbps != null) {
            InfoKvRow("Wi-Fi 信号 / 速率", "${env.wifiRssiDbm ?: "--"} dBm · ${env.linkSpeedMbps ?: "--"} Mbps")
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(NetPulseColors.BgDeep)
                .clickable { onCopyDot("dns.alidns.com") }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, tint = NetPulseColors.Cyan, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
            Text("免 VPN 方案：复制阿里 DoT (dns.alidns.com) 并前往系统私人 DNS", fontSize = 11.sp, color = NetPulseColors.Cyan)
        }
    }
}

@Composable
private fun InfoKvRow(k: String, v: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(k, fontSize = 11.5.sp, color = NetPulseColors.TextSecondary)
        Spacer(Modifier.width(12.dp))
        Text(
            text = v,
            fontSize = 11.5.sp,
            fontFamily = FontFamily.Monospace,
            color = NetPulseColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DeckTabBar(
    activeTab: DeckTab,
    isDiagnosticRunning: Boolean,
    onSelectTab: (DeckTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(NetPulseColors.BgDeep)
            .border(1.dp, NetPulseColors.GlassBorder, RoundedCornerShape(12.dp))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        DeckTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val icon = when (tab) {
                DeckTab.OVERVIEW -> Icons.Rounded.Timeline
                DeckTab.DNS_MATRIX -> Icons.Rounded.Dns
                DeckTab.SERVICES -> Icons.Rounded.Apps
                DeckTab.DIAGNOSTICS -> Icons.Rounded.NetworkCheck
            }
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) NetPulseColors.Cyan.copy(alpha = 0.20f) else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) NetPulseColors.Cyan.copy(alpha = 0.65f) else Color.Transparent,
                        shape = RoundedCornerShape(9.dp)
                    )
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 7.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) NetPulseColors.Cyan else NetPulseColors.TextSecondary,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = tab.label,
                    fontSize = 11.sp,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) NetPulseColors.Cyan else NetPulseColors.TextSecondary,
                    maxLines = 1
                )
                if (tab == DeckTab.DIAGNOSTICS && isDiagnosticRunning) {
                    Spacer(Modifier.width(3.dp))
                    PulsingStatusDot(NetPulseColors.Emerald, size = 5.dp)
                }
            }
        }
    }
}

@Composable
private fun OverviewTabContent(
    state: NetPulseUiState,
    onOptimize: () -> Unit,
    onDisconnect: () -> Unit,
    onToggleDnsLayer: () -> Unit,
    onToggleServiceLayer: () -> Unit,
    onToggleCamera: () -> Unit,
    onToggleMonitor: () -> Unit,
    onHighlightService: (String) -> Unit,
    onJumpToDiagnostics: () -> Unit
) {
    val activeDnsSrv = state.dnsServers.firstOrNull {
        (state.vpnState.isActive && it.id == state.vpnState.activeServerId) ||
            (!state.vpnState.isActive && it.primaryIp == state.environment.activeDnsIp)
    }
    val activeDnsMetric = activeDnsSrv?.let { state.dnsMetrics[it.id] }
    val activeMs = activeDnsMetric?.latestLatencyMs ?: activeDnsMetric?.avgLatencyMs ?: state.vpnState.lastForwardLatencyMs

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. One-Click Optimize CTA
        item {
            OneClickOptimizeButton(
                isOptimizing = state.isOptimizing,
                isTunnelActive = state.vpnState.isActive,
                activeServerLabel = "${state.vpnState.activeServerName} (${state.vpnState.activeUpstreamIp})",
                onOptimizeClick = onOptimize,
                onDisconnectClick = onDisconnect
            )
        }

        // Last optimization gain summary if present
        state.lastOptimization?.let { opt ->
            item {
                GlassPanel(borderColor = NetPulseColors.Emerald.copy(alpha = 0.6f)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("智能优选报告", style = MaterialTheme.typography.labelMedium, color = NetPulseColors.Emerald)
                        StatusPillBadge("评分 ${opt.recommendedScore}", NetPulseColors.Emerald)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${opt.recommendedServer.name} (${opt.recommendedServer.city} · ${opt.recommendedServer.primaryIp})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = NetPulseColors.TextPrimary
                    )
                    Text(text = opt.summary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // 2. Active Network Hop Route Card (e.g. 上海 ─── 14ms ───▶ 杭州 阿里公共 DNS)
        item {
            GlassPanel {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("实时网络跃点路径", style = MaterialTheme.typography.titleMedium)
                    StatusPillBadge(
                        text = activeMs?.let { "${it} ms" } ?: "探测中",
                        accent = qualityColor(activeDnsMetric?.quality ?: ProbeQuality.EXCELLENT)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.Start, modifier = Modifier.weight(1f)) {
                        Text("当前位置", fontSize = 10.sp, color = NetPulseColors.TextMuted)
                        Text(state.environment.city, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = NetPulseColors.Cyan)
                        Text(state.environment.publicIp, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    ) {
                        Text(
                            text = "━━ ${activeMs?.let { "${it}ms" } ?: "..."} ━━▶",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = NetPulseColors.Emerald
                        )
                        Text(
                            text = if (state.vpnState.isActive) "本地隧道直连" else "系统解析",
                            fontSize = 9.5.sp,
                            color = NetPulseColors.TextMuted
                        )
                    }
                    Column(horizontalAlignment = Alignment.End, modifier = Modifier.weight(1f)) {
                        Text("DNS 落地点", fontSize = 10.sp, color = NetPulseColors.TextMuted)
                        Text(
                            text = state.environment.activeDnsCity,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = NetPulseColors.Emerald,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = state.environment.activeDnsName,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    MapFilterChip("DNS 航线", state.showDnsArcsOnMap, NetPulseColors.Cyan, onToggleDnsLayer, Modifier.weight(1f))
                    MapFilterChip("应用航线", state.showServiceArcsOnMap, NetPulseColors.Violet, onToggleServiceLayer, Modifier.weight(1f))
                    MapFilterChip(
                        if (state.mapCameraMode == MapCameraMode.ROUTE_FOCUS) "路径聚焦" else "全国视角",
                        true,
                        NetPulseColors.Emerald,
                        onToggleCamera,
                        Modifier.weight(1f)
                    )
                    MapFilterChip(
                        if (state.isMonitoringActive) "探测中" else "已暂停",
                        state.isMonitoringActive,
                        if (state.isMonitoringActive) NetPulseColors.Cyan else NetPulseColors.Amber,
                        onToggleMonitor,
                        Modifier.weight(0.95f)
                    )
                }
            }
        }

        // 3. Featured Popular Apps Quick Pulse (B站 / 小红书 / 抖音)
        item {
            GlassPanel {
                Text("热门应用实时质量速览（点击定位路径）", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                val featured = state.serviceTargets.take(3)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    featured.forEach { svc ->
                        val m = state.serviceMetrics[svc.id]
                        val qColor = qualityColor(m?.quality ?: ProbeQuality.OFFLINE)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(NetPulseColors.BgDeep)
                                .border(1.dp, Color(svc.accentHex).copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable { onHighlightService(svc.id) }
                                .padding(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(svc.shortName, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(svc.accentHex))
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(qColor)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = m?.totalLatencyMs?.let { "${it} ms" } ?: "探测中",
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                color = NetPulseColors.TextPrimary
                            )
                            Text(
                                text = m?.edgeCity?.ifBlank { svc.defaultCity } ?: svc.defaultCity,
                                fontSize = 10.sp,
                                color = NetPulseColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // 4. Quick Entry Card for Deep Home Network & Wi-Fi Diagnostics
        item {
            GlassPanel(
                borderColor = NetPulseColors.Violet.copy(alpha = 0.65f),
                modifier = Modifier.clickable { onJumpToDiagnostics() }
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = NetPulseColors.Violet, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wi-Fi & 家庭网络全链路深度诊断", style = MaterialTheme.typography.titleMedium, color = NetPulseColors.TextPrimary)
                        Text(
                            "识别本机 TUN / 软路由透明代理 / 双重代理套娃 · 扫描信道拥堵 · Bufferbloat 评测与优化前后对比",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    StatusPillBadge("进入诊断", NetPulseColors.Violet)
                }
            }
        }
    }
}

@Composable
private fun MapFilterChip(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.clickable { onClick() },
        color = if (active) accent.copy(alpha = 0.16f) else NetPulseColors.BgDeep,
        shape = RoundedCornerShape(9.dp),
        border = BorderStroke(1.dp, if (active) accent.copy(alpha = 0.6f) else NetPulseColors.GlassBorder)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp)) {
            Text(
                text = label,
                fontSize = 10.5.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                color = if (active) accent else NetPulseColors.TextMuted,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DnsMatrixTabContent(
    servers: List<DnsServerConfig>,
    metrics: Map<String, DnsProbeMetrics>,
    activeDnsIp: String,
    activeVpnServerId: String?,
    highlightedArcId: String?,
    onHighlight: (String) -> Unit,
    onSwitch: (DnsServerConfig) -> Unit,
    onRemoveCustom: (String) -> Unit,
    onAddCustomClick: () -> Unit,
    onCopyDot: (String) -> Unit
) {
    val sorted = remember(servers, metrics) {
        servers.sortedWith(
            compareByDescending<DnsServerConfig> { metrics[it.id]?.score ?: -1 }
                .thenBy { metrics[it.id]?.avgLatencyMs ?: Int.MAX_VALUE }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("持续探测 ${servers.size} 个常用 DNS 节点", style = MaterialTheme.typography.bodySmall)
                Surface(
                    color = NetPulseColors.Cyan.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NetPulseColors.Cyan.copy(alpha = 0.5f)),
                    modifier = Modifier.clickable { onAddCustomClick() }
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, tint = NetPulseColors.Cyan, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(3.dp))
                        Text("添加自定义 DNS", fontSize = 11.sp, color = NetPulseColors.Cyan, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        items(sorted, key = { it.id }) { srv ->
            val m = metrics[srv.id]
            val isActive = (activeVpnServerId != null && activeVpnServerId == srv.id) ||
                (activeVpnServerId == null && srv.primaryIp == activeDnsIp)
            val isHighlighted = highlightedArcId == "dns_${srv.id}"
            val qColor = qualityColor(m?.quality ?: ProbeQuality.OFFLINE)

            GlassPanel(
                borderColor = when {
                    isActive -> NetPulseColors.Emerald
                    isHighlighted -> NetPulseColors.Cyan
                    else -> NetPulseColors.GlassBorder
                },
                modifier = Modifier.clickable { onHighlight(srv.id) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(srv.name, style = MaterialTheme.typography.titleMedium)
                            if (isActive) StatusPillBadge("生效中", NetPulseColors.Emerald)
                            StatusPillBadge(srv.city, NetPulseColors.Cyan)
                        }
                        Spacer(Modifier.height(3.dp))
                        Text(
                            text = "${srv.primaryIp}${if (srv.secondaryIp.isNotBlank()) " / ${srv.secondaryIp}" else ""} · ${m?.protocolUsed ?: "UDP"}",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = m?.latestLatencyMs?.let { "${it} ms" } ?: "--",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = qColor
                        )
                        Text(
                            text = "评分 ${m?.score ?: "--"}",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NetPulseColors.TextSecondary
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonSparklineChart(
                        historyMs = m?.historyMs ?: emptyList(),
                        accentColor = qColor,
                        modifier = Modifier
                            .weight(1f)
                            .height(28.dp)
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "均值 ${m?.avgLatencyMs ?: "--"}ms · 抖动 ${m?.jitterMs ?: 0}ms",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = NetPulseColors.TextSecondary
                        )
                        Text(
                            text = "丢包 ${"%.0f".format(java.util.Locale.US, m?.packetLossPercent ?: 0f)}%",
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if ((m?.packetLossPercent ?: 0f) > 5f) NetPulseColors.Coral else NetPulseColors.TextMuted
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (srv.dotHost.isNotBlank()) {
                            Surface(
                                color = NetPulseColors.BgDeep,
                                shape = RoundedCornerShape(8.dp),
                                border = BorderStroke(1.dp, NetPulseColors.GlassBorder),
                                modifier = Modifier.clickable { onCopyDot(srv.dotHost) }
                            ) {
                                Text(
                                    text = "复制 DoT",
                                    fontSize = 10.5.sp,
                                    color = NetPulseColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                        if (srv.isCustom) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "删除",
                                tint = NetPulseColors.Coral,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { onRemoveCustom(srv.id) }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(
                            color = NetPulseColors.BgDeep,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isHighlighted) NetPulseColors.Cyan else NetPulseColors.GlassBorder),
                            modifier = Modifier.clickable { onHighlight(srv.id) }
                        ) {
                            Text(
                                text = "地图路径",
                                fontSize = 11.sp,
                                color = if (isHighlighted) NetPulseColors.Cyan else NetPulseColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            )
                        }

                        Surface(
                            color = if (isActive) NetPulseColors.Emerald.copy(alpha = 0.22f) else NetPulseColors.Cyan.copy(alpha = 0.20f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (isActive) NetPulseColors.Emerald else NetPulseColors.Cyan),
                            modifier = Modifier.clickable { onSwitch(srv) }
                        ) {
                            Text(
                                text = if (isActive) "已切换" else "一键切换",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isActive) NetPulseColors.Emerald else NetPulseColors.Cyan,
                                modifier = Modifier.padding(horizontal = 11.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ServicesTabContent(
    targets: List<ServiceTarget>,
    metrics: Map<String, ServiceProbeMetrics>,
    highlightedArcId: String?,
    onHighlight: (String) -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Text(
                text = "实时探测 B站 / 小红书 / 抖音 等主流服务（点击任意卡片在地图高亮链路）",
                style = MaterialTheme.typography.bodySmall
            )
        }

        items(targets, key = { it.id }) { svc ->
            val m = metrics[svc.id]
            val qColor = qualityColor(m?.quality ?: ProbeQuality.OFFLINE)
            val brandColor = Color(svc.accentHex)
            val isHighlighted = highlightedArcId == "svc_${svc.id}"

            GlassPanel(
                borderColor = if (isHighlighted) brandColor else NetPulseColors.GlassBorder,
                modifier = Modifier.clickable { onHighlight(svc.id) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(brandColor)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(svc.name, style = MaterialTheme.typography.titleMedium)
                            StatusPillBadge(svc.category, brandColor)
                        }
                        Text(
                            text = "${svc.host} · 节点 ${m?.edgeCity?.ifBlank { svc.defaultCity } ?: svc.defaultCity}${if (!m?.resolvedIp.isNullOrBlank()) " (${m?.resolvedIp})" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = m?.totalLatencyMs?.let { "${it} ms" } ?: "--",
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = qColor
                        )
                        Text(
                            text = m?.quality?.label ?: "探测中",
                            fontSize = 10.sp,
                            color = qColor
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonSparklineChart(
                        historyMs = m?.historyMs ?: emptyList(),
                        accentColor = qColor,
                        modifier = Modifier
                            .weight(1f)
                            .height(26.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StageMiniStat("DNS", m?.dnsResolveMs)
                        StageMiniStat("TCP", m?.tcpConnectMs)
                        StageMiniStat("HTTP", m?.httpTtfbMs)
                    }
                }
            }
        }
    }
}

@Composable
private fun StageMiniStat(label: String, ms: Int?) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, fontSize = 9.sp, color = NetPulseColors.TextMuted)
        Text(
            text = ms?.let { "${it}ms" } ?: "--",
            fontFamily = FontFamily.Monospace,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = NetPulseColors.TextPrimary
        )
    }
}

@Composable
private fun AddCustomDnsDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, ip: String, doh: String, city: String) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var ip by remember { mutableStateOf("") }
    var doh by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("上海") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NetPulseColors.BgDeep,
        titleContentColor = NetPulseColors.TextPrimary,
        textContentColor = NetPulseColors.TextSecondary,
        title = { Text("添加自定义 DNS 服务器") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("名称（如：自建 AdGuard）") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = ip,
                    onValueChange = { ip = it },
                    label = { Text("IPv4 地址（必填，如 223.5.5.5）") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = city,
                    onValueChange = { city = it },
                    label = { Text("所在城市（用于地图标点，如 杭州）") },
                    singleLine = true
                )
                OutlinedTextField(
                    value = doh,
                    onValueChange = { doh = it },
                    label = { Text("DoH URL（选填）") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, ip, doh, city) },
                colors = ButtonDefaults.buttonColors(containerColor = NetPulseColors.Cyan, contentColor = NetPulseColors.BgVoid)
            ) {
                Text("添加", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = NetPulseColors.TextSecondary) }
        }
    )
}

@Composable
private fun ProbeSettingsDialog(
    intervalSec: Int,
    protocol: DnsProbeProtocol,
    isMonitoring: Boolean,
    onSelectInterval: (Int) -> Unit,
    onSelectProtocol: (DnsProbeProtocol) -> Unit,
    onToggleMonitoring: () -> Unit,
    onOpenPrivateDnsHelper: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = NetPulseColors.BgDeep,
        titleContentColor = NetPulseColors.TextPrimary,
        textContentColor = NetPulseColors.TextSecondary,
        title = { Text("探测引擎与切换设置") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("持续探测间隔", style = MaterialTheme.typography.labelMedium, color = NetPulseColors.Cyan)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(3, 5, 10, 30).forEach { sec ->
                        val active = intervalSec == sec
                        Surface(
                            color = if (active) NetPulseColors.Cyan.copy(alpha = 0.22f) else NetPulseColors.GlassCard,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (active) NetPulseColors.Cyan else NetPulseColors.GlassBorder),
                            modifier = Modifier.clickable { onSelectInterval(sec) }
                        ) {
                            Text(
                                "${sec}s",
                                color = if (active) NetPulseColors.Cyan else NetPulseColors.TextSecondary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }

                Text("DNS 探测协议", style = MaterialTheme.typography.labelMedium, color = NetPulseColors.Cyan)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    DnsProbeProtocol.entries.forEach { p ->
                        val active = p == protocol
                        Surface(
                            color = if (active) NetPulseColors.Emerald.copy(alpha = 0.18f) else NetPulseColors.GlassCard,
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, if (active) NetPulseColors.Emerald else NetPulseColors.GlassBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectProtocol(p) }
                        ) {
                            Text(
                                text = p.displayName,
                                color = if (active) NetPulseColors.Emerald else NetPulseColors.TextPrimary,
                                fontSize = 12.5.sp,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                HorizontalDivider(color = NetPulseColors.GlassBorder)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("后台持续探测", fontSize = 13.sp, color = NetPulseColors.TextPrimary)
                    Surface(
                        color = (if (isMonitoring) NetPulseColors.Cyan else NetPulseColors.Amber).copy(alpha = 0.18f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable { onToggleMonitoring() }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Icon(
                                imageVector = if (isMonitoring) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = if (isMonitoring) NetPulseColors.Cyan else NetPulseColors.Amber,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (isMonitoring) "运行中" else "已暂停",
                                color = if (isMonitoring) NetPulseColors.Cyan else NetPulseColors.Amber,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                Surface(
                    color = NetPulseColors.GlassCard,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, NetPulseColors.GlassBorderBright),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenPrivateDnsHelper() }
                ) {
                    Text(
                        text = "无 VPN 图标切换：复制 DoT 地址并前往系统「私人 DNS」",
                        fontSize = 11.5.sp,
                        color = NetPulseColors.Cyan,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成", color = NetPulseColors.Cyan) }
        }
    )
}

package com.netpulse.app.ui.components

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Router
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.app.diagnostics.BaselineComparisonResult
import com.netpulse.app.diagnostics.BaselineSnapshot
import com.netpulse.app.diagnostics.DiagnosticAnalyzer
import com.netpulse.app.diagnostics.DiagnosticProgressUpdate
import com.netpulse.app.diagnostics.DiagnosticStage
import com.netpulse.app.diagnostics.FullDiagnosticReport
import com.netpulse.app.diagnostics.NetworkTopologyOption
import com.netpulse.app.diagnostics.ProxyMode
import com.netpulse.app.diagnostics.RouterBrandOption
import com.netpulse.app.ui.theme.NetPulseColors
import com.netpulse.app.ui.theme.gradeColor
import com.netpulse.app.ui.theme.severityColor
import java.util.Locale

@Composable
fun DeepDiagnosticsPanel(
    isRunning: Boolean,
    progress: DiagnosticProgressUpdate,
    report: FullDiagnosticReport?,
    savedBaseline: BaselineSnapshot?,
    comparison: BaselineComparisonResult?,
    selectedTopology: NetworkTopologyOption,
    selectedBrand: RouterBrandOption,
    onStartDiagnostic: (isRetest: Boolean) -> Unit,
    onLockBaseline: () -> Unit,
    onClearBaseline: () -> Unit,
    onSelectTopology: (NetworkTopologyOption) -> Unit,
    onSelectBrand: (RouterBrandOption) -> Unit,
    onRequestLocationPermission: () -> Unit,
    onQuickApplyFastestDns: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val checkedGuideSteps = remember(selectedTopology, selectedBrand, report?.reportId) {
        mutableStateMapOf<Int, Boolean>()
    }

    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Control & Sequential Pipeline Stepper Card
        item {
            DiagnosticControlCard(
                isRunning = isRunning,
                progress = progress,
                hasBaseline = savedBaseline != null,
                onStartFresh = { onStartDiagnostic(false) },
                onStartRetest = { onStartDiagnostic(true) },
                onRequestLocationPermission = onRequestLocationPermission
            )
        }

        if (report == null && !isRunning) {
            item {
                GlassPanel {
                    Text(
                        text = "严格顺序 4 阶段家庭网络 & Wi-Fi 深度诊断",
                        style = MaterialTheme.typography.titleMedium,
                        color = NetPulseColors.Cyan
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "专为复杂家庭网络（光猫、软路由/旁路由透明代理、本机 Clash TUN、Mesh Wi-Fi）设计。系统将在诊断期间自动暂停后台探针，严格串行执行，避免吞吐测试污染空闲延迟基准：",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    listOf(
                        "前置 · 代理环境与套娃识别：检测本地 TUN 网卡、198.18.0.0/15 Fake-IP、软路由透明代理与国内外分流，标红双重代理风险",
                        "阶段 1 · Wi-Fi 射频与信道扫描：读取 Wi-Fi 5/6/7、频宽、RSSI/SNR、接口丢包，扫描周边 AP 给出 2.4G(1/6/11) 与 5G 非 DFS 干净信道",
                        "阶段 2 · 空闲逐跳延迟与路由追踪：30 包网关 + 纯 IP 公网 Ping、前 5 跳追踪识别光猫双重 NAT 与软路由转发",
                        "阶段 3 · 未缓存 DNS 对比：识别 Fake-IP / 多层 DNS 转发链路并对比网关/公共 DNS 未缓存耗时",
                        "阶段 4 · 满载吞吐量与缓冲膨胀：测速同时采样满载延迟，评估 Bufferbloat (A+~F) 与 RPM 响应力，并支持优化前后同参数对比表"
                    ).forEach { line ->
                        Text(
                            text = "• $line",
                            style = MaterialTheme.typography.bodySmall,
                            color = NetPulseColors.TextPrimary.copy(alpha = 0.88f),
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
            return@LazyColumn
        }

        if (report != null) {
            // 2. Proxy Alert Banner (RED alert if Double Proxy!)
            if (report.proxyReport.warningBanner != null) {
                item {
                    val isCritical = report.proxyReport.proxyMode == ProxyMode.DOUBLE_PROXY
                    val accent = if (isCritical) NetPulseColors.Coral else NetPulseColors.Amber
                    GlassPanel(
                        borderColor = accent,
                        backgroundColor = accent.copy(alpha = 0.14f)
                    ) {
                        Row(verticalAlignment = Alignment.Top) {
                            Icon(
                                imageVector = Icons.Rounded.Warning,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = report.proxyReport.proxyMode.title,
                                    color = accent,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.5.sp
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = report.proxyReport.warningBanner,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NetPulseColors.TextPrimary
                                )
                            }
                        }
                    }
                }
            }

            // 3. Before vs. After Benchmark Comparison Table (if re-test was performed!)
            if (comparison != null) {
                item {
                    BeforeAfterComparisonCard(
                        comparison = comparison,
                        onClearBaseline = onClearBaseline
                    )
                }
            }

            // 4. Baseline Summary Card (Proxy Mode + Physical Wi-Fi + Idle/Load Metrics)
            item {
                BaselineSummaryCard(
                    report = report,
                    hasSavedBaseline = savedBaseline != null,
                    onLockBaseline = onLockBaseline
                )
            }

            // 5. Ranked Bottlenecks (Phys vs Proxy separated!)
            item {
                GlassPanel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("核心瓶颈排行（按真实体验影响）", style = MaterialTheme.typography.titleMedium)
                        StatusPillBadge("${report.bottlenecks.size} 项发现", NetPulseColors.Cyan)
                    }
                    Spacer(Modifier.height(8.dp))
                    report.bottlenecks.forEachIndexed { idx, b ->
                        val sevColor = severityColor(b.severity)
                        if (idx > 0) {
                            HorizontalDivider(
                                color = NetPulseColors.GlassBorder.copy(alpha = 0.5f),
                                modifier = Modifier.padding(vertical = 8.dp)
                            )
                        }
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(sevColor.copy(alpha = 0.2f))
                                        .border(1.dp, sevColor, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "${b.rank}",
                                        color = sevColor,
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                Text(
                                    text = b.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = NetPulseColors.TextPrimary,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPillBadge(b.domain.label, NetPulseColors.Violet)
                                StatusPillBadge(b.severity.label, sevColor)
                            }
                            Spacer(Modifier.height(5.dp))
                            Text(text = b.impactSummary, style = MaterialTheme.typography.bodySmall, color = NetPulseColors.TextPrimary.copy(alpha = 0.9f))
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = "实测依据：${b.measuredEvidence}",
                                style = MaterialTheme.typography.labelSmall,
                                color = NetPulseColors.TextSecondary
                            )
                        }
                    }
                }
            }

            // 6. Stage 1 RF Spectrum & Channel Recommendations
            item {
                WifiRfDetailsCard(
                    report = report,
                    onRequestLocationPermission = onRequestLocationPermission
                )
            }

            // 7. Stage 2 & 3 Details: 5-Hop Traceroute + Uncached DNS Benchmark
            item {
                TracerouteAndDnsDetailsCard(
                    report = report,
                    onQuickApplyFastestDns = onQuickApplyFastestDns
                )
            }

            // 8. Stratified 4-Layer Optimization Plan
            item {
                GlassPanel {
                    Text("分层优化方案（物理层与代理层解耦）", style = MaterialTheme.typography.titleMedium, color = NetPulseColors.Emerald)
                    Spacer(Modifier.height(8.dp))
                    report.stratifiedPlan.forEachIndexed { idx, section ->
                        if (idx > 0) Spacer(Modifier.height(10.dp))
                        val border = if (section.highlightAlert) NetPulseColors.Coral else NetPulseColors.GlassBorder
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (section.highlightAlert) NetPulseColors.Coral.copy(alpha = 0.10f)
                                    else NetPulseColors.BgDeep.copy(alpha = 0.72f)
                                )
                                .border(1.dp, border.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                                .padding(10.dp)
                        ) {
                            Text(
                                text = section.categoryTitle,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = if (section.highlightAlert) NetPulseColors.Coral else NetPulseColors.Cyan
                            )
                            Text(
                                text = section.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = NetPulseColors.TextSecondary
                            )
                            Spacer(Modifier.height(6.dp))
                            section.actions.forEach { act ->
                                Text(
                                    text = "▸ $act",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = NetPulseColors.TextPrimary,
                                    modifier = Modifier.padding(vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 9. Interactive Topology & Router Brand Step-by-Step Guide Wizard
            item {
                val guideSteps = remember(selectedTopology, selectedBrand, report.reportId) {
                    DiagnosticAnalyzer.buildTopologyStepByStepGuide(selectedTopology, selectedBrand, report)
                }
                GlassPanel(borderColor = NetPulseColors.Cyan.copy(alpha = 0.65f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Router, contentDescription = null, tint = NetPulseColors.Cyan, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("下一步交互引导 · 精准路由点击指南", style = MaterialTheme.typography.titleMedium)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "选择您的家庭网络拓扑与路由器系统，立即生成可逐项勾选的实操设置清单：",
                        style = MaterialTheme.typography.bodySmall
                    )

                    Spacer(Modifier.height(8.dp))
                    Text("1) 家庭网络拓扑", style = MaterialTheme.typography.labelSmall, color = NetPulseColors.Cyan)
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(NetworkTopologyOption.entries) { opt ->
                            val selected = opt == selectedTopology
                            Surface(
                                color = if (selected) NetPulseColors.Cyan.copy(alpha = 0.22f) else NetPulseColors.BgDeep,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (selected) NetPulseColors.Cyan else NetPulseColors.GlassBorder),
                                modifier = Modifier.clickable { onSelectTopology(opt) }
                            ) {
                                Text(
                                    text = opt.label,
                                    color = if (selected) NetPulseColors.Cyan else NetPulseColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(8.dp))
                    Text("2) 主路由 / 软路由系统", style = MaterialTheme.typography.labelSmall, color = NetPulseColors.Cyan)
                    Spacer(Modifier.height(4.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(RouterBrandOption.entries) { brand ->
                            val selected = brand == selectedBrand
                            Surface(
                                color = if (selected) NetPulseColors.Emerald.copy(alpha = 0.20f) else NetPulseColors.BgDeep,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, if (selected) NetPulseColors.Emerald else NetPulseColors.GlassBorder),
                                modifier = Modifier.clickable { onSelectBrand(brand) }
                            ) {
                                Text(
                                    text = brand.label,
                                    color = if (selected) NetPulseColors.Emerald else NetPulseColors.TextSecondary,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    guideSteps.forEachIndexed { idx, stepText ->
                        val done = checkedGuideSteps[idx] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { checkedGuideSteps[idx] = !done }
                                .background(
                                    if (done) NetPulseColors.Emerald.copy(alpha = 0.10f)
                                    else NetPulseColors.BgDeep.copy(alpha = 0.65f)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (done) NetPulseColors.Emerald else NetPulseColors.TextMuted,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stepText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (done) NetPulseColors.TextSecondary else NetPulseColors.TextPrimary
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    Spacer(Modifier.height(4.dp))
                    Button(
                        onClick = { onStartDiagnostic(true) },
                        enabled = !isRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = NetPulseColors.Emerald,
                            contentColor = NetPulseColors.BgVoid
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("我已完成调整 · 按同参数复测生成对比表", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticControlCard(
    isRunning: Boolean,
    progress: DiagnosticProgressUpdate,
    hasBaseline: Boolean,
    onStartFresh: () -> Unit,
    onStartRetest: () -> Unit,
    onRequestLocationPermission: () -> Unit
) {
    val animProgress by animateFloatAsState(targetValue = progress.fraction, label = "diagProg")

    GlassPanel(
        borderColor = if (isRunning) NetPulseColors.Cyan else NetPulseColors.GlassBorderBright,
        modifier = Modifier.animateContentSize()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.NetworkCheck, contentDescription = null, tint = NetPulseColors.Cyan, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Column {
                    Text("Wi-Fi & 家庭网络深度诊断", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (isRunning) progress.stage.title else "严格顺序 · 零负载污染 · 代理/物理分离",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isRunning) NetPulseColors.Cyan else NetPulseColors.TextSecondary
                    )
                }
            }
            StatusPillBadge(
                text = if (isRunning) "${(animProgress * 100).toInt()}%" else if (hasBaseline) "已存基准" else "就绪",
                accent = if (isRunning) NetPulseColors.Cyan else if (hasBaseline) NetPulseColors.Emerald else NetPulseColors.TextSecondary
            )
        }

        if (isRunning || progress.stage == DiagnosticStage.COMPLETED) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { animProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = if (progress.stage == DiagnosticStage.COMPLETED) NetPulseColors.Emerald else NetPulseColors.Cyan,
                trackColor = NetPulseColors.BgDeep
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = progress.detail,
                style = MaterialTheme.typography.bodySmall,
                color = NetPulseColors.TextPrimary.copy(alpha = 0.9f)
            )
            Spacer(Modifier.height(6.dp))
            // 5-Step Sequential Pipeline Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                listOf("代理", "射频", "逐跳", "DNS", "满载").forEachIndexed { idx, label ->
                    val stepNum = idx + 1
                    val done = progress.stage.stepIndex > stepNum || progress.stage == DiagnosticStage.COMPLETED
                    val active = progress.stage.stepIndex == stepNum && isRunning
                    val c = when {
                        done -> NetPulseColors.Emerald
                        active -> NetPulseColors.Cyan
                        else -> NetPulseColors.TextMuted
                    }
                    Text(
                        text = if (done) "✓$label" else "${stepNum}.$label",
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = if (active || done) FontWeight.Bold else FontWeight.Normal,
                        color = c
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onStartFresh,
                enabled = !isRunning,
                colors = ButtonDefaults.buttonColors(
                    containerColor = NetPulseColors.Cyan,
                    contentColor = NetPulseColors.BgVoid
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text(if (isRunning) "诊断执行中..." else "全链路深度诊断", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
            }

            if (hasBaseline) {
                OutlinedButton(
                    onClick = onStartRetest,
                    enabled = !isRunning,
                    border = BorderStroke(1.dp, NetPulseColors.Emerald.copy(alpha = 0.7f)),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(0.9f)
                ) {
                    Icon(Icons.Rounded.CompareArrows, contentDescription = null, tint = NetPulseColors.Emerald, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("同参复测对比", color = NetPulseColors.Emerald, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun BaselineSummaryCard(
    report: FullDiagnosticReport,
    hasSavedBaseline: Boolean,
    onLockBaseline: () -> Unit
) {
    val proxy = report.proxyReport
    val wifi = report.wifiRfReport
    val idle = report.idleStabilityReport
    val load = report.throughputReport
    val bloatColor = gradeColor(load.grade)

    GlassPanel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("基准摘要", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPillBadge(
                    text = proxy.proxyMode.shortLabel,
                    accent = if (proxy.proxyMode.isAlert) NetPulseColors.Coral else NetPulseColors.Cyan
                )
                Surface(
                    color = NetPulseColors.BgDeep,
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NetPulseColors.GlassBorderBright),
                    modifier = Modifier.clickable { onLockBaseline() }
                ) {
                    Text(
                        text = if (hasSavedBaseline) "更新优化前基准" else "锁定为优化前基准",
                        fontSize = 10.5.sp,
                        color = NetPulseColors.Cyan,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text("${proxy.osInfo} · ${proxy.regionLabel}", style = MaterialTheme.typography.labelSmall)
        if (proxy.domesticExitIp != null || proxy.overseasExitIp != null) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = "国内出口: ${proxy.domesticExitIp ?: "--"} (${proxy.domesticExitLocation ?: "--"})  |  海外出口: ${proxy.overseasExitIp ?: "--"} (${proxy.overseasExitLocation ?: "--"})",
                style = MaterialTheme.typography.labelSmall,
                color = if (proxy.splitRoutingDetected) NetPulseColors.Violet else NetPulseColors.TextSecondary
            )
        }

        Spacer(Modifier.height(10.dp))

        // 2x3 Metric Grid
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = "下行 / 上行吞吐",
                value = "${"%.1f".format(Locale.US, load.downloadMbps)} / ${"%.1f".format(Locale.US, load.uploadMbps)}",
                unit = "Mbps",
                accent = NetPulseColors.Cyan,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "缓冲膨胀 / RPM",
                value = "${load.grade.grade} · ${load.responsivenessRpm ?: "--"}",
                unit = "满载 ${fmtMs(listOfNotNull(load.loadedDownloadRttMs, load.loadedUploadRttMs).maxOrNull())}",
                accent = bloatColor,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = "网关空闲 (30包)",
                value = fmtMs(idle.gatewayPing?.avgMs),
                unit = "丢包 ${"%.1f".format(Locale.US, idle.gatewayPing?.lossPercent ?: 0f)}% · 抖动 ${fmtMs(idle.gatewayPing?.jitterMs)}",
                accent = if ((idle.gatewayPing?.lossPercent ?: 0f) > 1f) NetPulseColors.Coral else NetPulseColors.Emerald,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "公网直连纯IP",
                value = fmtMs(idle.primaryPublicPing?.avgMs),
                unit = "${idle.primaryPublicPing?.targetIp ?: "--"} · 丢包 ${"%.1f".format(Locale.US, idle.primaryPublicPing?.lossPercent ?: 0f)}%",
                accent = if ((idle.primaryPublicPing?.lossPercent ?: 0f) > 1f) NetPulseColors.Coral else NetPulseColors.Cyan,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = "Wi-Fi 物理层",
                value = "${wifi.bandLabel} Ch${wifi.channel}",
                unit = "${wifi.channelWidthMhz}MHz · ${wifi.txLinkSpeedMbps}Mbps · ${wifi.rssiDbm}dBm",
                accent = if (wifi.bandLabel == "5 GHz") NetPulseColors.Emerald else NetPulseColors.Amber,
                modifier = Modifier.weight(1f)
            )
            MetricTile(
                label = "DNS 未缓存耗时",
                value = "${report.dnsBenchmarkReport.entries.firstOrNull { it.isCurrentActive }?.uncachedLatencyMs ?: "--"} ms",
                unit = "最快公网 ${report.dnsBenchmarkReport.fastestPublicMs ?: "--"} ms",
                accent = if (report.dnsBenchmarkReport.hasChainBloatSuspected) NetPulseColors.Amber else NetPulseColors.Emerald,
                modifier = Modifier.weight(1f)
            )
        }

        Spacer(Modifier.height(8.dp))
        Text(
            text = "瓶颈归因：${load.bottleneckAttribution}",
            style = MaterialTheme.typography.bodySmall,
            color = NetPulseColors.TextPrimary.copy(alpha = 0.92f)
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(NetPulseColors.BgDeep.copy(alpha = 0.85f))
            .border(1.dp, accent.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(text = label, fontSize = 10.sp, color = NetPulseColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 14.5.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(text = unit, fontSize = 9.5.sp, color = NetPulseColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun WifiRfDetailsCard(
    report: FullDiagnosticReport,
    onRequestLocationPermission: () -> Unit
) {
    val wifi = report.wifiRfReport
    GlassPanel {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Wifi, contentDescription = null, tint = NetPulseColors.Cyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("阶段 1 · Wi-Fi 射频与周边信道扫描", style = MaterialTheme.typography.titleMedium)
            }
            if (!wifi.scanPermissionGranted) {
                Surface(
                    color = NetPulseColors.Amber.copy(alpha = 0.2f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.clickable { onRequestLocationPermission() }
                ) {
                    Text(
                        "授予扫描权限",
                        color = NetPulseColors.Amber,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = "${wifi.ssid} · ${wifi.wifiStandardLabel} · 频段 ${wifi.bandLabel} (${wifi.frequencyMhz} MHz) · 信道 ${wifi.channel}${if (wifi.isCurrentChannelDfs) " [DFS]" else ""} · 频宽 ${wifi.channelWidthMhz} MHz",
            style = MaterialTheme.typography.bodySmall,
            color = NetPulseColors.TextPrimary
        )
        Text(
            text = "RSSI ${wifi.rssiDbm} dBm · 估算 SNR ${wifi.estimatedSnrDb} dB · 协商 Tx/Rx ${wifi.txLinkSpeedMbps}/${wifi.rxLinkSpeedMbps} Mbps · 接口(${wifi.interfaceName})丢包 Rx:${wifi.rxDrops}/Tx:${wifi.txDrops}",
            style = MaterialTheme.typography.labelSmall
        )
        Text(
            text = wifi.china6GHzNote,
            style = MaterialTheme.typography.labelSmall,
            color = NetPulseColors.TextMuted
        )

        Spacer(Modifier.height(10.dp))
        if (wifi.scanPermissionGranted) {
            ChannelSpectrumBarChart(
                title = "2.4 GHz 竞争 AP 分布（仅推荐 1/6/11）",
                channels = wifi.channelCongestion24G,
                recommendedChannel = wifi.recommended24GChannel
            )
            Spacer(Modifier.height(12.dp))
            ChannelSpectrumBarChart(
                title = "5 GHz 竞争 AP 分布（黄柱为 DFS 雷达信道）",
                channels = wifi.channelCongestion5G,
                recommendedChannel = wifi.recommended5GChannel
            )
        } else {
            Text(
                text = "未开启位置权限，Android 系统限制读取周边 Wi-Fi 列表。点击右上角「授予扫描权限」后重跑诊断即可绘制 2.4G / 5G 实时信道拥堵图。",
                style = MaterialTheme.typography.bodySmall,
                color = NetPulseColors.Amber
            )
        }
    }
}

@Composable
private fun TracerouteAndDnsDetailsCard(
    report: FullDiagnosticReport,
    onQuickApplyFastestDns: (String) -> Unit
) {
    val idle = report.idleStabilityReport
    val dns = report.dnsBenchmarkReport

    GlassPanel {
        Text("阶段 2 · 前 5 跳路由追踪", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(4.dp))
        if (idle.doubleNatDetected) {
            StatusPillBadge("⚠ 检测到连续两层私网 IP（光猫未桥接 / 双重 NAT）", NetPulseColors.Amber)
            Spacer(Modifier.height(6.dp))
        }
        idle.tracerouteHops.forEach { hop ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "H${hop.ttl}",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = NetPulseColors.Cyan,
                    fontSize = 11.5.sp,
                    modifier = Modifier.width(26.dp)
                )
                Text(
                    text = hop.ip,
                    fontFamily = FontFamily.Monospace,
                    color = NetPulseColors.TextPrimary,
                    fontSize = 11.5.sp,
                    modifier = Modifier.width(112.dp)
                )
                Text(
                    text = hop.classification,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (hop.isPrivateLan) NetPulseColors.Emerald else NetPulseColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = fmtMs(hop.rttMs),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.5.sp,
                    color = NetPulseColors.TextPrimary
                )
            }
        }

        HorizontalDivider(
            color = NetPulseColors.GlassBorder.copy(alpha = 0.6f),
            modifier = Modifier.padding(vertical = 10.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("阶段 3 · 未缓存 DNS 解析延迟对比", style = MaterialTheme.typography.titleMedium)
            if (dns.fastestPublicIp != null) {
                Surface(
                    color = NetPulseColors.Emerald.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, NetPulseColors.Emerald.copy(alpha = 0.55f)),
                    modifier = Modifier.clickable { onQuickApplyFastestDns(dns.fastestPublicIp) }
                ) {
                    Text(
                        text = "切换最快 ${dns.fastestPublicIp}",
                        fontSize = 10.5.sp,
                        color = NetPulseColors.Emerald,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "生效模式：${dns.activeDnsModeDescription}",
            style = MaterialTheme.typography.labelSmall,
            color = NetPulseColors.Cyan
        )
        Spacer(Modifier.height(6.dp))
        val maxDnsMs = (dns.entries.mapNotNull { it.uncachedLatencyMs }.maxOrNull() ?: 100).coerceAtLeast(30)
        dns.entries.forEach { entry ->
            val ms = entry.uncachedLatencyMs
            val ratio = if (ms != null) (ms.toFloat() / maxDnsMs).coerceIn(0.08f, 1f) else 0f
            val barColor = when {
                ms == null -> NetPulseColors.Coral
                entry.isFakeIp -> NetPulseColors.Violet
                ms <= 35 -> NetPulseColors.Emerald
                ms <= 80 -> NetPulseColors.Cyan
                else -> NetPulseColors.Amber
            }
            Column(modifier = Modifier.padding(vertical = 3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${entry.label} (${entry.serverIp})${if (entry.isFakeIp) " [Fake-IP]" else ""}",
                        fontSize = 11.5.sp,
                        color = if (entry.isCurrentActive) NetPulseColors.Cyan else NetPulseColors.TextPrimary,
                        fontWeight = if (entry.isCurrentActive) FontWeight.Bold else FontWeight.Normal
                    )
                    Text(
                        text = ms?.let { "${it} ms" } ?: "超时",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        color = barColor
                    )
                }
                Spacer(Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(NetPulseColors.BgDeep)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(ratio)
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(barColor)
                    )
                }
            }
        }
    }
}

@Composable
private fun BeforeAfterComparisonCard(
    comparison: BaselineComparisonResult,
    onClearBaseline: () -> Unit
) {
    GlassPanel(borderColor = NetPulseColors.Emerald) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CompareArrows, contentDescription = null, tint = NetPulseColors.Emerald, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("优化前 vs. 优化后 基准对比表", style = MaterialTheme.typography.titleMedium, color = NetPulseColors.Emerald)
            }
            Text(
                text = "清除基准",
                fontSize = 11.sp,
                color = NetPulseColors.TextMuted,
                modifier = Modifier.clickable { onClearBaseline() }
            )
        }

        if (comparison.warningNote != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "⚠ 对比提示：${comparison.warningNote}",
                style = MaterialTheme.typography.labelSmall,
                color = NetPulseColors.Amber
            )
        } else {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "✓ 已校验：优化前后代理模式（${comparison.after.proxyMode.shortLabel}）与纯 IP 测试节点（${comparison.after.primaryTargetIp}）完全一致",
                style = MaterialTheme.typography.labelSmall,
                color = NetPulseColors.Emerald
            )
        }

        Spacer(Modifier.height(8.dp))
        // Table Header
        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Text("指标项", fontSize = 10.5.sp, color = NetPulseColors.TextMuted, modifier = Modifier.weight(1.25f))
            Text("优化前", fontSize = 10.5.sp, color = NetPulseColors.TextMuted, modifier = Modifier.weight(0.85f))
            Text("优化后", fontSize = 10.5.sp, color = NetPulseColors.TextMuted, modifier = Modifier.weight(0.85f))
            Text("变化", fontSize = 10.5.sp, color = NetPulseColors.TextMuted, modifier = Modifier.weight(1.1f))
        }
        HorizontalDivider(color = NetPulseColors.GlassBorder)
        comparison.rows.forEach { row ->
            val deltaColor = when (row.improved) {
                true -> NetPulseColors.Emerald
                false -> NetPulseColors.Coral
                null -> NetPulseColors.TextSecondary
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(row.metricName, fontSize = 11.sp, color = NetPulseColors.TextPrimary, modifier = Modifier.weight(1.25f))
                Text(row.beforeValue, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = NetPulseColors.TextSecondary, modifier = Modifier.weight(0.85f))
                Text(row.afterValue, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = NetPulseColors.TextPrimary, modifier = Modifier.weight(0.85f))
                Text(row.deltaLabel, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = deltaColor, modifier = Modifier.weight(1.1f))
            }
            HorizontalDivider(color = NetPulseColors.GlassBorder.copy(alpha = 0.35f))
        }
    }
}

private fun fmtMs(value: Float?): String {
    return if (value == null) "--" else "${"%.1f".format(Locale.US, value)} ms"
}

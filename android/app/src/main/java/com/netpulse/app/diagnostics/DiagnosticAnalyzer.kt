package com.netpulse.app.diagnostics

import android.content.Context
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToInt

object DiagnosticAnalyzer {

    private const val PREF_NAME = "netpulse_diag_baseline"
    private const val KEY_BASELINE_JSON = "baseline_snapshot_v1"

    fun gradeBufferbloat(worstDeltaMs: Float?): BufferbloatGrade {
        if (worstDeltaMs == null) return BufferbloatGrade.UNKNOWN
        return when {
            worstDeltaMs <= 8f -> BufferbloatGrade.A_PLUS
            worstDeltaMs <= 25f -> BufferbloatGrade.A
            worstDeltaMs <= 60f -> BufferbloatGrade.B
            worstDeltaMs <= 120f -> BufferbloatGrade.C
            worstDeltaMs <= 250f -> BufferbloatGrade.D
            else -> BufferbloatGrade.F
        }
    }

    fun rankBottlenecks(
        proxy: ProxyEnvironmentReport,
        wifi: WifiRfReport,
        idle: IdleStabilityReport,
        dns: DnsBenchmarkReport,
        load: ThroughputBufferbloatReport
    ): List<RankedBottleneck> {
        val raw = mutableListOf<RankedBottleneck>()

        // 1. Double proxy (套娃) - highest real-world impact!
        if (proxy.proxyMode == ProxyMode.DOUBLE_PROXY) {
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "检测到双重代理（套娃）冲突",
                    domain = BottleneckDomain.PROXY_LAYER,
                    severity = SeverityLevel.CRITICAL,
                    impactSummary = "本机 TUN 与上游软路由透明代理同时生效，导致流量二次加解密与多跳转发，吞吐剧降且延迟抖动翻倍。",
                    measuredEvidence = proxy.evidenceNotes.joinToString("；")
                )
            )
        }

        // 2. Gateway packet loss or severe Wi-Fi jitter
        val gwLoss = idle.gatewayPing?.lossPercent ?: 0f
        val gwAvg = idle.gatewayPing?.avgMs ?: 0f
        val gwJitter = idle.gatewayPing?.jitterMs ?: 0f
        if (gwLoss >= 2f || gwAvg > 18f || gwJitter > 10f) {
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "本地 Wi-Fi / 局域网链路存在丢包或高抖动",
                    domain = BottleneckDomain.WIFI_RF,
                    severity = if (gwLoss >= 5f || gwAvg > 35f) SeverityLevel.CRITICAL else SeverityLevel.MODERATE,
                    impactSummary = "手机到路由器第一跳就不稳定，任何 DNS 或代理优化都无法掩盖底层无线丢包。",
                    measuredEvidence = "网关均值 ${fmtMs(gwAvg)} / 抖动 ${fmtMs(gwJitter)} / 丢包 ${fmtPct(gwLoss)}"
                )
            )
        }

        // 3. Severe Wi-Fi signal / 2.4 GHz congestion / DFS channel
        if (wifi.isWifiConnected) {
            if (wifi.bandLabel == "2.4 GHz") {
                raw.add(
                    RankedBottleneck(
                        rank = 0,
                        title = "当前驻留在拥挤的 2.4 GHz 频段",
                        domain = BottleneckDomain.WIFI_RF,
                        severity = if (wifi.txLinkSpeedMbps in 1..100) SeverityLevel.CRITICAL else SeverityLevel.MODERATE,
                        impactSummary = "2.4 GHz 频宽窄且受蓝牙/邻居干扰严重，易导致网速受限与延迟突刺。",
                        measuredEvidence = "${wifi.wifiStandardLabel} · Ch ${wifi.channel} (${wifi.channelWidthMhz}MHz) · 协商 ${wifi.txLinkSpeedMbps} Mbps · RSSI ${wifi.rssiDbm} dBm"
                    )
                )
            } else if (wifi.rssiDbm in -119..-74) {
                raw.add(
                    RankedBottleneck(
                        rank = 0,
                        title = "5 GHz 无线信号过弱导致降速重传",
                        domain = BottleneckDomain.WIFI_RF,
                        severity = SeverityLevel.MODERATE,
                        impactSummary = "弱信号下 MCS 速率骤降并触发大量 MAC 层重传，表现为刷视频缓冲或游戏跳 Ping。",
                        measuredEvidence = "RSSI ${wifi.rssiDbm} dBm · 估算 SNR ${wifi.estimatedSnrDb} dB · 协商 ${wifi.txLinkSpeedMbps} Mbps"
                    )
                )
            }

            if (wifi.isCurrentChannelDfs) {
                raw.add(
                    RankedBottleneck(
                        rank = 0,
                        title = "5 GHz 位于 DFS 雷达信道 (Ch ${wifi.channel})",
                        domain = BottleneckDomain.WIFI_RF,
                        severity = SeverityLevel.MINOR,
                        impactSummary = "触发雷达退避时路由器会强制切换信道或瞬断 30-60 秒，建议切换至非 DFS 信道 Ch ${wifi.recommended5GChannel}。",
                        measuredEvidence = "当前 Ch ${wifi.channel} (DFS) -> 推荐非 DFS 信道 Ch ${wifi.recommended5GChannel}"
                    )
                )
            }
        }

        // 4. Severe Bufferbloat under load
        if (load.grade == BufferbloatGrade.D || load.grade == BufferbloatGrade.F || load.grade == BufferbloatGrade.C) {
            val delta = listOfNotNull(load.downloadBloatDeltaMs, load.uploadBloatDeltaMs).maxOrNull() ?: 0f
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "满载缓冲膨胀 (Bufferbloat 等级 ${load.grade.grade})",
                    domain = BottleneckDomain.BROADBAND_ACCESS,
                    severity = if (load.grade == BufferbloatGrade.D || load.grade == BufferbloatGrade.F) SeverityLevel.CRITICAL else SeverityLevel.MODERATE,
                    impactSummary = "家中有人下载、刷高清视频或上传云盘时，路由器/光猫队列积压导致延迟暴涨 +${delta.roundToInt()} ms。",
                    measuredEvidence = "空闲 ${fmtMs(load.idleRttMs)} -> 满载下行 ${fmtMs(load.loadedDownloadRttMs)} / 上行 ${fmtMs(load.loadedUploadRttMs)} · RPM ${load.responsivenessRpm ?: "--"}"
                )
            )
        }

        // 5. Optical Modem Double-NAT detected in 5-hop traceroute
        if (idle.doubleNatDetected) {
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "检测到内网双层路由 / 光猫未桥接 (双重 NAT)",
                    domain = BottleneckDomain.BROADBAND_ACCESS,
                    severity = SeverityLevel.MODERATE,
                    impactSummary = "路由追踪前两跳均为私有内网 IP，说明光猫仍处于路由模式或存在多级 NAT，增加转发开销且影响联机/P2P。",
                    measuredEvidence = idle.tracerouteHops.take(3).joinToString(" -> ") { "H${it.ttl}:${it.ip}" }
                )
            )
        }

        // 6. Uncached DNS bloat / slow chain
        val activeDnsMs = dns.entries.firstOrNull { it.isCurrentActive }?.uncachedLatencyMs
        if (dns.hasChainBloatSuspected || (activeDnsMs != null && activeDnsMs > 90)) {
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "DNS 未缓存解析链路偏慢 (${activeDnsMs} ms)",
                    domain = BottleneckDomain.DNS_LAYER,
                    severity = if ((activeDnsMs ?: 0) > 150) SeverityLevel.MODERATE else SeverityLevel.MINOR,
                    impactSummary = "打开 App 首页、图片流与冷启动网页首包变慢；若使用软路由，常见原因为多层 DNS 转发叠加。",
                    measuredEvidence = "当前 ${dns.activeDnsIp} (${activeDnsMs} ms) vs 最快公共 DNS ${dns.fastestPublicLabel} (${dns.fastestPublicMs} ms)"
                )
            )
        }

        // 7. Background bandwidth interference
        if (idle.backgroundTrafficWarning) {
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "空闲期存在较高后台流量占用",
                    domain = BottleneckDomain.LOCAL_DEVICE,
                    severity = SeverityLevel.MINOR,
                    impactSummary = "系统后台同步/云备份在空闲测速期占用带宽，可能轻微干扰延迟基准。",
                    measuredEvidence = "空闲背景速率约 ${"%.0f".format(Locale.US, idle.idleBackgroundKbps)} KB/s"
                )
            )
        }

        // 8. Public ISP loss when gateway itself is clean
        val pubLoss = idle.primaryPublicPing?.lossPercent ?: 0f
        if (pubLoss >= 3f && gwLoss < 1f) {
            raw.add(
                RankedBottleneck(
                    rank = 0,
                    title = "运营商外网出口存在丢包 (${fmtPct(pubLoss)})",
                    domain = BottleneckDomain.BROADBAND_ACCESS,
                    severity = SeverityLevel.CRITICAL,
                    impactSummary = "局域网第一跳正常但公网直连 IP 丢包，瓶颈位于光猫光衰、外线质量或运营商城域网出口。",
                    measuredEvidence = "网关丢包 ${fmtPct(gwLoss)} vs 公网 ${idle.primaryPublicPing?.targetIp} 丢包 ${fmtPct(pubLoss)}"
                )
            )
        }

        if (raw.isEmpty()) {
            raw.add(
                RankedBottleneck(
                    rank = 1,
                    title = "当前网络整体健康，未发现严重瓶颈",
                    domain = BottleneckDomain.WIFI_RF,
                    severity = SeverityLevel.MINOR,
                    impactSummary = "物理 Wi-Fi、空闲延迟、DNS 与缓冲膨胀均处于良好区间，可按需微调 DNS 与非 DFS 信道以获得更低延迟。",
                    measuredEvidence = "网关 ${fmtMs(gwAvg)} · 公网 ${fmtMs(idle.primaryPublicPing?.avgMs)} · Bufferbloat ${load.grade.grade}"
                )
            )
        }

        return raw.sortedByDescending { it.severity.weight }
            .mapIndexed { idx, item -> item.copy(rank = idx + 1) }
    }

    fun buildStratifiedPlan(
        proxy: ProxyEnvironmentReport,
        wifi: WifiRfReport,
        idle: IdleStabilityReport,
        dns: DnsBenchmarkReport,
        load: ThroughputBufferbloatReport
    ): List<OptimizationActionSection> {
        val sections = mutableListOf<OptimizationActionSection>()

        // Layer 1: Proxy & Split-Routing Specific
        when (proxy.proxyMode) {
            ProxyMode.DOUBLE_PROXY -> sections.add(
                OptimizationActionSection(
                    categoryTitle = "1. 代理与分流专项（🔴 解除双重代理套娃）",
                    subtitle = "优先解决本机 TUN 与软路由透明代理冲突",
                    domain = BottleneckDomain.PROXY_LAYER,
                    highlightAlert = true,
                    actions = listOf(
                        "立即二选一：在当前 Wi-Fi 下关闭手机端 Clash/Mihomo/VPN 的 TUN 模式，交由软路由统一分流；或将手机连接至不走软路由的直连 SSID。",
                        "排查国内主流域名（B站、抖音、小红书、微信）是否误入代理节点，确保 GeoSite:CN / ChinaIP 直连规则生效。",
                        "若保留软路由透明代理，检查其 Fake-IP (198.18.0.0/15) 与手机本地 DNS 缓存是否冲突，关闭套娃后点击下方「按同参数复测对比」。"
                    )
                )
            )
            ProxyMode.LOCAL_TUN -> sections.add(
                OptimizationActionSection(
                    categoryTitle = "1. 代理与分流专项（本机 TUN / 虚拟网卡）",
                    subtitle = "降低虚拟网卡转发与国内分流损耗",
                    domain = BottleneckDomain.PROXY_LAYER,
                    actions = listOf(
                        "确认上游路由器未同时开启透明代理，避免隐性双重代理（套娃）。",
                        "在代理客户端中将 TUN 协议栈优先调整为 system 或 mixed（减少 gVisor 用户态 CPU 拷贝开销），MTU 保持 1500 或 1420（若走 WireGuard）。",
                        "核查分流规则，确保国内 App 与 223.5.5.5 / 119.29.29.29 走 DIRECT 直连，避免国内流量绕行海外节点。",
                        "若需测量物理宽带纯速度，建议临时关闭本机代理后复测一次以区分宽带瓶颈与节点瓶颈。"
                    )
                )
            )
            ProxyMode.SOFT_ROUTER_TRANSPARENT -> sections.add(
                OptimizationActionSection(
                    categoryTitle = "1. 代理与分流专项（软路由 / 旁路由透明代理）",
                    subtitle = "排查软路由 CPU、回程路由与多层 DNS 转发链",
                    domain = BottleneckDomain.PROXY_LAYER,
                    actions = listOf(
                        "满载测速时登录软路由后台观察 top/htop CPU 占用（特别是软中断 si%），低功耗 ARM/老旧 x86 软路由在开启加解密后易成为百兆/千兆瓶颈。",
                        "若为旁路由架构：检查主路由 DHCP 下发的网关/DNS 是否一致，并在旁路由关闭「动态伪装」冲突项或排查 ICMP 重定向 / 非对称路由问题。",
                        "精简 DNS 转发链条：避免 OpenClash/PassWall + MosDNS + AdGuardHome + SmartDNS 三四层串联叠加，建议最多保留两层并启用乐观缓存。"
                    )
                )
            )
            ProxyMode.NO_PROXY -> sections.add(
                OptimizationActionSection(
                    categoryTitle = "1. 代理与分流状态（物理直连）",
                    subtitle = "当前无代理干扰，测量数据直接反映物理 Wi-Fi 与宽带质量",
                    domain = BottleneckDomain.PROXY_LAYER,
                    actions = listOf(
                        "当前处于干净的物理直连状态，可直接信任下方 Wi-Fi 射频、逐跳延迟与吞吐量结论。"
                    )
                )
            )
        }

        // Layer 2: Local Quick Optimizations
        val localActions = mutableListOf<String>()
        if (dns.fastestPublicIp != null && dns.fastestPublicIp != dns.activeDnsIp) {
            localActions.add("一键切换 DNS：将解析切换至本次未缓存实测最快的 ${dns.fastestPublicLabel} (${dns.fastestPublicIp}，${dns.fastestPublicMs} ms)，或使用系统私人 DNS (DoT)。")
        } else {
            localActions.add("当前 DNS 延迟表现良好，可在 NetPulse「DNS 矩阵」中持续观测抖动并在波动时一键切换。")
        }
        if (idle.backgroundTrafficWarning) {
            localActions.add("检测到空闲期存在约 ${"%.0f".format(Locale.US, idle.idleBackgroundKbps)} KB/s 后台流量，游戏/视频会议前可暂停云相册同步与系统大文件更新。")
        }
        localActions.add("在系统设置中关闭激进的 Wi-Fi 省电/休眠限速策略，防止长连接待机丢包。")

        sections.add(
            OptimizationActionSection(
                categoryTitle = "2. 本地设备快速优化",
                subtitle = "无需改动硬件，立即可执行的终端优化",
                domain = BottleneckDomain.LOCAL_DEVICE,
                actions = localActions
            )
        )

        // Layer 3: Router & Wireless RF Optimization (uses REAL scan data!)
        val rfActions = mutableListOf<String>()
        rfActions.add("信道精准推荐（基于周边 ${wifi.totalNearbyAps} 个 AP 实测）：2.4 GHz 仅选 1/6/11 中的「信道 ${wifi.recommended24GChannel}」；5 GHz 推荐避开雷达退避的非 DFS「信道 ${wifi.recommended5GChannel}」。")
        if (wifi.isCurrentChannelDfs) {
            rfActions.add("当前 5 GHz 处于 DFS 信道 ${wifi.channel}，强烈建议改回 Ch ${wifi.recommended5GChannel}（36-48 或 149-161），避免雷达检测触发 1 分钟断网。")
        }
        if (wifi.bandLabel == "2.4 GHz" || wifi.channelWidthMhz < 80) {
            rfActions.add("在路由器 5 GHz 无线设置中将频宽解锁至 80 MHz（周边干扰少且终端支持 Wi-Fi 6 可尝试 160 MHz），并开启 802.11ax (Wi-Fi 6)、OFDMA 与 WMM。")
        } else {
            rfActions.add("当前 5 GHz 频宽 ${wifi.channelWidthMhz} MHz，确认路由器已启用 OFDMA、MU-MIMO 与 WMM 无线多媒体队列。")
        }
        rfActions.add("评估「双频合一 (Smart Connect / Band Steering)」：若在弱信号边缘频繁掉回 2.4 GHz 或卡顿，建议拆分独立 5G SSID；Mesh 用户可适当微调漫游踢除阈值（如 -72 dBm）并关闭闲置的访客 Wi-Fi。")

        sections.add(
            OptimizationActionSection(
                categoryTitle = "3. 路由器与无线射频优化",
                subtitle = "针对物理层速度与抗干扰的核心配置",
                domain = BottleneckDomain.WIFI_RF,
                actions = rfActions
            )
        )

        // Layer 4: Broadband Access & SQM/Bufferbloat
        val accessActions = mutableListOf<String>()
        if (idle.doubleNatDetected) {
            accessActions.add("光猫改桥接（FTTH 重点）：前 5 跳追踪发现连续两层内网 IP（双重 NAT），建议联系运营商或进入光猫后台改为「桥接模式」，改由主路由/软路由 PPPoE 拨号，并关闭光猫自带 Wi-Fi 减少同频干扰。")
        } else {
            accessActions.add("光纤宽带 (FTTH) 健康自查：确保光猫为桥接模式并关闭光猫自带 Wi-Fi；如外网丢包，检查光猫接收光功率（正常区间 -8 至 -25 dBm，低于 -27 dBm 需报修熔纤/法兰）。")
        }
        if (load.grade == BufferbloatGrade.C || load.grade == BufferbloatGrade.D || load.grade == BufferbloatGrade.F) {
            val dlCap = (load.downloadMbps * 0.90f).roundToInt().coerceAtLeast(10)
            val ulCap = (load.uploadMbps * 0.88f).roundToInt().coerceAtLeast(5)
            accessActions.add("开启 SQM / QoS 治理缓冲膨胀（当前等级 ${load.grade.grade}）：在主路由或 OpenWrt 软路由安装并开启 SQM（推荐队列算法 CAKE 或 fq_codel），下行限速设为实测值的 ~90%（约 $dlCap Mbps）、上行 ~88%（约 $ulCap Mbps），可立即将满载延迟压回 20ms 以内。")
        } else {
            accessActions.add("当前缓冲膨胀等级为 ${load.grade.grade}，队列控制良好；若有线电视宽带 (Cable/DOCSIS) 出现间歇丢包，需检查调制解调器下行功率 (-7~+7 dBmV)、SNR (>33 dB) 及不可纠正错误计数。")
        }

        sections.add(
            OptimizationActionSection(
                categoryTitle = "4. 接入层、光猫与缓冲膨胀治理",
                subtitle = "光纤/宽带底层稳定性与满载防卡顿",
                domain = BottleneckDomain.BROADBAND_ACCESS,
                actions = accessActions
            )
        )

        return sections
    }

    /** Generates exact clickable router UI guide tailored to selected topology + brand */
    fun buildTopologyStepByStepGuide(
        topology: NetworkTopologyOption,
        brand: RouterBrandOption,
        report: FullDiagnosticReport
    ): List<String> {
        val ch24 = report.wifiRfReport.recommended24GChannel
        val ch5 = report.wifiRfReport.recommended5GChannel
        val fastDns = report.dnsBenchmarkReport.fastestPublicIp ?: "223.5.5.5"

        val steps = mutableListOf<String>()

        // Topology-specific architecture step
        when (topology) {
            NetworkTopologyOption.SINGLE_ROUTER -> {
                steps.add("【拓扑确认】单路由器架构：确保光猫已改桥接并关闭光猫无线，由主路由唯一承担拨号、DHCP 和 NAT。")
            }
            NetworkTopologyOption.SOFT_ROUTER_AP -> {
                steps.add("【拓扑确认】软路由 + AP 架构：无线路由器必须设为「AP 有线中继模式」（关闭二级 DHCP/NAT），软路由统一负责拨号、SQM 和代理分流。")
            }
            NetworkTopologyOption.SIDE_ROUTER -> {
                steps.add("【拓扑确认】旁路由 + 主路由架构：若使用旁路由网关模式，在旁路由关闭 DHCP、开启 IP 动态伪装（或关闭主路由硬件加速以防非对称丢包）；手机连接时切勿再开启本机 Clash TUN。")
            }
            NetworkTopologyOption.MESH_SYSTEM -> {
                steps.add("【拓扑确认】Mesh 多节点架构：优先使用有线回程；无线回程时主子节点间信号应优于 -65 dBm，避免双频合一反复踢掉 5G 终端。")
            }
        }

        // Brand-specific exact menu navigation steps
        when (brand) {
            RouterBrandOption.OPENWRT -> {
                steps.add("【OpenWrt / iStoreOS 无线】网络 -> 无线 -> 5GHz 编辑：国家代码选 CN，信道锁定 Ch $ch5，频宽选 80MHz（或 160MHz），开启 WMM。")
                steps.add("【OpenWrt DNS 精简】若装有 OpenClash + MosDNS + AdGuardHome，建议仅保留 OpenClash (Redir-Host/Fake-IP) + 上游 $fastDns，避免多层转发。")
                steps.add("【OpenWrt 防缓冲膨胀】网络 -> SQM QoS：勾选启用，队列规则选 cake / piece_of_cake.qos，上下行限速填实测宽带的 88%-90%。")
            }
            RouterBrandOption.ASUS_MERLIN -> {
                steps.add("【华硕 / 梅林 无线】无线网络 -> 一般设置：关闭「Smart Connect 双频合一」测试独立 5G；2.4G 固定信道 $ch24 (20MHz)，5G 固定信道 $ch5 (80/160MHz)，取消勾选「自动包含 DFS 信道」。")
                steps.add("【华硕 DNS】内部网络 (LAN) -> DHCP 服务器 -> DNS Server 1 填入 $fastDns。")
                steps.add("【华硕 QoS】QoS 带宽管理 -> 开启 Adaptive QoS 或 Cake QoS（梅林固件），填入实际带宽防止上传打满卡顿。")
            }
            RouterBrandOption.XIAOMI -> {
                steps.add("【小米 / 红米路由】常用设置 -> Wi-Fi 设置：建议临时关闭「双频合一」，5G 无线信道手动改为 $ch5，频宽选 80MHz/160MHz，开启 Wi-Fi 6 模式；2.4G 信道改为 $ch24。")
                steps.add("【小米 DNS】常用设置 -> 上网设置 -> 手动配置 DNS，首选 $fastDns，备选 119.29.29.29。")
                steps.add("【小米 QoS】高级设置 -> QoS 智能限速：开启「游戏优先」模式，手动准确录入实测上/下行带宽。")
            }
            RouterBrandOption.TPLINK -> {
                steps.add("【TP-Link 路由】路由设置 -> 无线设置：关闭「多频合一」或分别微调；2.4G 固定信道 $ch24 (20MHz)，5G 固定信道 $ch5 (80MHz)，开启 OFDMA 与 MU-MIMO。")
                steps.add("【TP-Link 上网/DNS】上网设置 -> 高级设置 -> 手动设置 DNS 服务器：$fastDns。")
                steps.add("【TP-Link 访客网络】无线设置 -> 关闭不使用的访客 Wi-Fi 以减少 Beacon 空口开销。")
            }
            RouterBrandOption.HUAWEI -> {
                steps.add("【华为路由 / 智慧生活 App】Wi-Fi 设置 -> 高级设置：按需关闭「双频优选」测试纯 5G 稳定性；5G 信道调整至 $ch5，关闭闲置访客 Wi-Fi。")
                steps.add("【华为手游加速】在智慧生活 App 开启「游戏加速 / QoS 智联优先」，并确认联网方式为宽带直拨（非光猫二级路由）。")
            }
            RouterBrandOption.IKUAI_OPENWRT -> {
                steps.add("【爱快主路由】网络设置 -> DHCP 服务端：确认下发网关/DNS 指向准确；在「流控分流 -> 智能流控」开启基于宽带上限的队列流控治理缓冲膨胀。")
                steps.add("【OpenWrt 旁路由】网络 -> 接口 -> LAN：关闭 DHCP 服务器，关闭 IPv6 冲突通告，将代理内核切换至 Meta/Sing-box 并精简 DNS 链路。")
            }
            RouterBrandOption.OTHER -> {
                steps.add("【通用无线配置】2.4 GHz 锁定信道 $ch24（20MHz），5 GHz 锁定非 DFS 信道 $ch5（80/160MHz），开启 Wi-Fi 6 / OFDMA / WMM，关闭闲置访客网络。")
                steps.add("【通用 DNS / QoS】DHCP DNS 设为 $fastDns；若满载延迟飙升，开启路由器 QoS/SQM 并将上下行限速设为实测的 90%。")
            }
        }

        steps.add("【优化后复测验证】应用上述修改后，保持相同的测试位置与代理状态，点击下方「按同参数复测并生成前后对比表」验证优化收益！")
        return steps
    }

    fun toSnapshot(report: FullDiagnosticReport): BaselineSnapshot {
        val loadedWorst = listOfNotNull(
            report.throughputReport.loadedDownloadRttMs,
            report.throughputReport.loadedUploadRttMs
        ).maxOrNull()
        val activeDnsMs = report.dnsBenchmarkReport.entries.firstOrNull { it.isCurrentActive }?.uncachedLatencyMs
        return BaselineSnapshot(
            timestampMs = report.timestampMs,
            proxyMode = report.proxyReport.proxyMode,
            primaryTargetIp = report.idleStabilityReport.primaryPublicPing?.targetIp ?: "223.5.5.5",
            wifiStandard = report.wifiRfReport.wifiStandardLabel,
            wifiChannel = report.wifiRfReport.channel,
            wifiWidthMhz = report.wifiRfReport.channelWidthMhz,
            rssiDbm = report.wifiRfReport.rssiDbm,
            txLinkSpeedMbps = report.wifiRfReport.txLinkSpeedMbps,
            gatewayAvgMs = report.idleStabilityReport.gatewayPing?.avgMs,
            gatewayLossPercent = report.idleStabilityReport.gatewayPing?.lossPercent ?: 0f,
            publicAvgMs = report.idleStabilityReport.primaryPublicPing?.avgMs,
            publicJitterMs = report.idleStabilityReport.primaryPublicPing?.jitterMs,
            publicLossPercent = report.idleStabilityReport.primaryPublicPing?.lossPercent ?: 0f,
            activeDnsUncachedMs = activeDnsMs,
            downloadMbps = report.throughputReport.downloadMbps,
            uploadMbps = report.throughputReport.uploadMbps,
            loadedRttMs = loadedWorst,
            bufferbloatGrade = report.throughputReport.grade,
            responsivenessRpm = report.throughputReport.responsivenessRpm
        )
    }

    fun compareBaselines(before: BaselineSnapshot, after: BaselineSnapshot): BaselineComparisonResult {
        val proxyMatched = before.proxyMode == after.proxyMode
        val targetMatched = before.primaryTargetIp == after.primaryTargetIp
        val warn = buildList {
            if (!proxyMatched) add("代理模式发生变化（${before.proxyMode.shortLabel} -> ${after.proxyMode.shortLabel}）")
            if (!targetMatched) add("公网测速目标 IP 不同（${before.primaryTargetIp} vs ${after.primaryTargetIp}）")
        }.joinToString("；").ifBlank { null }

        val rows = listOf(
            buildFloatRow("Wi-Fi 协商速率", before.txLinkSpeedMbps.toFloat(), after.txLinkSpeedMbps.toFloat(), "Mbps", higherIsBetter = true),
            buildFloatRow("网关空闲延迟", before.gatewayAvgMs, after.gatewayAvgMs, "ms", higherIsBetter = false),
            buildFloatRow("公网空闲延迟", before.publicAvgMs, after.publicAvgMs, "ms", higherIsBetter = false),
            buildFloatRow("公网抖动 (Jitter)", before.publicJitterMs, after.publicJitterMs, "ms", higherIsBetter = false),
            buildFloatRow("公网丢包率", before.publicLossPercent, after.publicLossPercent, "%", higherIsBetter = false),
            buildFloatRow("DNS 未缓存解析", before.activeDnsUncachedMs?.toFloat(), after.activeDnsUncachedMs?.toFloat(), "ms", higherIsBetter = false),
            buildFloatRow("下行吞吐量", before.downloadMbps, after.downloadMbps, "Mbps", higherIsBetter = true),
            buildFloatRow("上行吞吐量", before.uploadMbps, after.uploadMbps, "Mbps", higherIsBetter = true),
            buildFloatRow("满载延迟 (Loaded)", before.loadedRttMs, after.loadedRttMs, "ms", higherIsBetter = false),
            ComparisonMetricRow(
                metricName = "缓冲膨胀评级",
                beforeValue = before.bufferbloatGrade.grade,
                afterValue = after.bufferbloatGrade.grade,
                deltaLabel = "${before.bufferbloatGrade.grade} -> ${after.bufferbloatGrade.grade}",
                improved = when {
                    before.bufferbloatGrade == after.bufferbloatGrade -> null
                    before.bufferbloatGrade == BufferbloatGrade.UNKNOWN || after.bufferbloatGrade == BufferbloatGrade.UNKNOWN -> null
                    else -> after.bufferbloatGrade.ordinal < before.bufferbloatGrade.ordinal
                }
            )
        )

        return BaselineComparisonResult(
            before = before,
            after = after,
            proxyModeMatched = proxyMatched,
            targetIpMatched = targetMatched,
            warningNote = warn,
            rows = rows
        )
    }

    private fun buildFloatRow(
        name: String,
        before: Float?,
        after: Float?,
        unit: String,
        higherIsBetter: Boolean
    ): ComparisonMetricRow {
        if (before == null || after == null) {
            return ComparisonMetricRow(
                name,
                before?.let { "${"%.1f".format(Locale.US, it)} $unit" } ?: "--",
                after?.let { "${"%.1f".format(Locale.US, it)} $unit" } ?: "--",
                "--",
                null
            )
        }
        val diff = after - before
        val pct = if (before > 0.01f) (diff * 100f / before) else 0f
        val sign = if (diff > 0f) "+" else ""
        val improved = when {
            kotlin.math.abs(diff) < 0.3f -> null
            higherIsBetter -> diff > 0f
            else -> diff < 0f
        }
        val deltaText = if (kotlin.math.abs(diff) < 0.3f) {
            "持平"
        } else {
            "$sign${"%.1f".format(Locale.US, diff)} $unit (${sign}${pct.roundToInt()}%)"
        }
        return ComparisonMetricRow(
            metricName = name,
            beforeValue = "${"%.1f".format(Locale.US, before)} $unit",
            afterValue = "${"%.1f".format(Locale.US, after)} $unit",
            deltaLabel = deltaText,
            improved = improved
        )
    }

    fun saveBaseline(context: Context, snapshot: BaselineSnapshot) {
        val json = JSONObject().apply {
            put("ts", snapshot.timestampMs)
            put("proxy", snapshot.proxyMode.name)
            put("targetIp", snapshot.primaryTargetIp)
            put("std", snapshot.wifiStandard)
            put("ch", snapshot.wifiChannel)
            put("w", snapshot.wifiWidthMhz)
            put("rssi", snapshot.rssiDbm)
            put("tx", snapshot.txLinkSpeedMbps)
            snapshot.gatewayAvgMs?.let { put("gwAvg", it.toDouble()) }
            put("gwLoss", snapshot.gatewayLossPercent.toDouble())
            snapshot.publicAvgMs?.let { put("pubAvg", it.toDouble()) }
            snapshot.publicJitterMs?.let { put("pubJit", it.toDouble()) }
            put("pubLoss", snapshot.publicLossPercent.toDouble())
            snapshot.activeDnsUncachedMs?.let { put("dnsMs", it) }
            put("dl", snapshot.downloadMbps.toDouble())
            put("ul", snapshot.uploadMbps.toDouble())
            snapshot.loadedRttMs?.let { put("loaded", it.toDouble()) }
            put("grade", snapshot.bufferbloatGrade.name)
            snapshot.responsivenessRpm?.let { put("rpm", it) }
        }
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BASELINE_JSON, json.toString())
            .apply()
    }

    fun loadBaseline(context: Context): BaselineSnapshot? {
        val raw = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BASELINE_JSON, null) ?: return null
        return runCatching {
            val j = JSONObject(raw)
            BaselineSnapshot(
                timestampMs = j.getLong("ts"),
                proxyMode = ProxyMode.valueOf(j.getString("proxy")),
                primaryTargetIp = j.optString("targetIp", "223.5.5.5"),
                wifiStandard = j.optString("std", "--"),
                wifiChannel = j.optInt("ch", 0),
                wifiWidthMhz = j.optInt("w", 80),
                rssiDbm = j.optInt("rssi", -99),
                txLinkSpeedMbps = j.optInt("tx", 0),
                gatewayAvgMs = if (j.has("gwAvg")) j.getDouble("gwAvg").toFloat() else null,
                gatewayLossPercent = j.optDouble("gwLoss", 0.0).toFloat(),
                publicAvgMs = if (j.has("pubAvg")) j.getDouble("pubAvg").toFloat() else null,
                publicJitterMs = if (j.has("pubJit")) j.getDouble("pubJit").toFloat() else null,
                publicLossPercent = j.optDouble("pubLoss", 0.0).toFloat(),
                activeDnsUncachedMs = if (j.has("dnsMs")) j.getInt("dnsMs") else null,
                downloadMbps = j.optDouble("dl", 0.0).toFloat(),
                uploadMbps = j.optDouble("ul", 0.0).toFloat(),
                loadedRttMs = if (j.has("loaded")) j.getDouble("loaded").toFloat() else null,
                bufferbloatGrade = BufferbloatGrade.valueOf(j.optString("grade", BufferbloatGrade.UNKNOWN.name)),
                responsivenessRpm = if (j.has("rpm")) j.getInt("rpm") else null
            )
        }.getOrNull()
    }

    fun clearBaseline(context: Context) {
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_BASELINE_JSON)
            .apply()
    }

    private fun fmtMs(v: Float?): String = if (v == null) "--" else "${"%.1f".format(Locale.US, v)} ms"
    private fun fmtPct(v: Float): String = "${"%.1f".format(Locale.US, v)}%"
}

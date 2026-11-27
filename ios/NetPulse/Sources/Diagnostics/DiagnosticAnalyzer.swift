import Foundation

enum DiagnosticAnalyzer {

    private static let baselineKey = "netpulse_ios_baseline_snapshot_v1"

    static func gradeBufferbloat(_ worstDeltaMs: Double?) -> BufferbloatGrade {
        guard let d = worstDeltaMs else { return .unknown }
        if d <= 8 { return .aPlus }
        if d <= 25 { return .a }
        if d <= 60 { return .b }
        if d <= 120 { return .c }
        if d <= 250 { return .d }
        return .f
    }

    static func rankBottlenecks(
        proxy: ProxyEnvironmentReport,
        wifi: WifiLinkReport,
        idle: IdleStabilityReport,
        dns: DnsBenchmarkReport,
        load: ThroughputBufferbloatReport
    ) -> [RankedBottleneck] {
        var raw: [RankedBottleneck] = []

        if proxy.proxyMode == .doubleProxy {
            raw.append(RankedBottleneck(
                rank: 0, title: "检测到双重代理（套娃）冲突",
                domain: .proxyLayer, severity: .critical,
                impactSummary: "本机代理 TUN 与上游软路由透明代理同时生效，双层加解密导致吞吐骤降且延迟抖动倍增。",
                measuredEvidence: proxy.evidenceNotes.joined(separator: "；")
            ))
        }

        let gwLoss = idle.gatewayPing?.lossPercent ?? 0
        let gwAvg = idle.gatewayPing?.avgMs ?? 0
        let gwJit = idle.gatewayPing?.jitterMs ?? 0
        if gwLoss >= 2 || gwAvg > 18 || gwJit > 10 {
            raw.append(RankedBottleneck(
                rank: 0, title: "本地 Wi-Fi / 局域网第一跳存在丢包或高抖动",
                domain: .wifiRf, severity: (gwLoss >= 5 || gwAvg > 35) ? .critical : .moderate,
                impactSummary: "手机到路由器无线链路不稳定，优先排查是否误连 2.4 GHz、同频干扰或弱信号穿墙。",
                measuredEvidence: "网关均值 \(fmtMs(gwAvg)) / 抖动 \(fmtMs(gwJit)) / 丢包 \(fmtPct(gwLoss))"
            ))
        }

        if load.grade == .c || load.grade == .d || load.grade == .f {
            let delta = [load.downloadBloatDeltaMs, load.uploadBloatDeltaMs].compactMap { $0 }.max() ?? 0
            raw.append(RankedBottleneck(
                rank: 0, title: "满载缓冲膨胀 (Bufferbloat 等级 \(load.grade.rawValue))",
                domain: .broadbandAccess, severity: (load.grade == .d || load.grade == .f) ? .critical : .moderate,
                impactSummary: "下载或上传云盘时路由器队列积压导致延迟飙升 +\(Int(delta.rounded())) ms。",
                measuredEvidence: "空闲 \(fmtMs(load.idleRttMs)) -> 满载下行 \(fmtMs(load.loadedDownloadRttMs)) / 上行 \(fmtMs(load.loadedUploadRttMs)) · RPM \(load.responsivenessRpm.map(String.init) ?? "--")"
            ))
        }

        if idle.doubleNatDetected {
            raw.append(RankedBottleneck(
                rank: 0, title: "前 5 跳发现双层内网路由 / 光猫未桥接 (双重 NAT)",
                domain: .broadbandAccess, severity: .moderate,
                impactSummary: "光猫仍处于路由模式或存在二级路由 NAT，增加转发延迟且影响 P2P/联机稳定性。",
                measuredEvidence: idle.tracerouteHops.prefix(3).map { "H\($0.ttl):\($0.ip)" }.joined(separator: " -> ")
            ))
        }

        let activeDnsMs = dns.entries.first(where: { $0.isCurrentActive })?.uncachedLatencyMs
        if dns.hasChainBloatSuspected || (activeDnsMs ?? 0) > 90 {
            raw.append(RankedBottleneck(
                rank: 0, title: "DNS 未缓存解析链路偏慢 (\(activeDnsMs ?? 0) ms)",
                domain: .dnsLayer, severity: (activeDnsMs ?? 0) > 150 ? .moderate : .minor,
                impactSummary: "App 首页冷启动和图片加载变慢；若使用软路由常见于 OpenClash + MosDNS + AdGuardHome 多层串联。",
                measuredEvidence: "当前 \(dns.activeDnsIp) (\(activeDnsMs ?? 0) ms) vs 最快公网 \(dns.fastestPublicLabel ?? "--") (\(dns.fastestPublicMs ?? 0) ms)"
            ))
        }

        if idle.backgroundTrafficWarning {
            raw.append(RankedBottleneck(
                rank: 0, title: "空闲期存在较高后台流量占用",
                domain: .localDevice, severity: .minor,
                impactSummary: "iCloud 照片同步或后台更新在测速期占用带宽，可能轻微抬高延迟基准。",
                measuredEvidence: "空闲背景速率约 \(Int(idle.idleBackgroundKbps.rounded())) KB/s"
            ))
        }

        let pubLoss = idle.primaryPublicPing?.lossPercent ?? 0
        if pubLoss >= 3 && gwLoss < 1 {
            raw.append(RankedBottleneck(
                rank: 0, title: "运营商外网出口存在丢包 (\(fmtPct(pubLoss)))",
                domain: .broadbandAccess, severity: .critical,
                impactSummary: "本地局域网干净但直连公网 IP 丢包，瓶颈位于光猫光衰或运营商外线。",
                measuredEvidence: "网关丢包 \(fmtPct(gwLoss)) vs 公网丢包 \(fmtPct(pubLoss))"
            ))
        }

        if raw.isEmpty {
            raw.append(RankedBottleneck(
                rank: 1, title: "当前家庭网络整体表现健康",
                domain: .wifiRf, severity: .minor,
                impactSummary: "无线第一跳、空闲延迟、DNS 与缓冲膨胀均处于良好区间。",
                measuredEvidence: "网关 \(fmtMs(gwAvg)) · 公网 \(fmtMs(idle.primaryPublicPing?.avgMs)) · Bufferbloat \(load.grade.rawValue)"
            ))
        }

        return raw
            .sorted { $0.severity.weight > $1.severity.weight }
            .enumerated()
            .map { idx, item in
                RankedBottleneck(
                    rank: idx + 1, title: item.title, domain: item.domain,
                    severity: item.severity, impactSummary: item.impactSummary, measuredEvidence: item.measuredEvidence
                )
            }
    }

    static func buildStratifiedPlan(
        proxy: ProxyEnvironmentReport,
        wifi: WifiLinkReport,
        idle: IdleStabilityReport,
        dns: DnsBenchmarkReport,
        load: ThroughputBufferbloatReport
    ) -> [OptimizationActionSection] {
        var sections: [OptimizationActionSection] = []

        switch proxy.proxyMode {
        case .doubleProxy:
            sections.append(OptimizationActionSection(
                categoryTitle: "1. 代理与分流专项（🔴 解除双重代理套娃）",
                subtitle: "优先消除 iPhone 本机代理与软路由透明代理冲突",
                domain: .proxyLayer,
                actions: [
                    "立即二选一：在家里 Wi-Fi 下关闭 iPhone 端的 Shadowrocket / Surge / Clash / Stash 代理开关（或在客户端设置家庭 SSID 自动直连），交由软路由统一分流。",
                    "确认国内 App（B站、小红书、抖音、微信）命中 GeoSite:CN / ChinaIP 直连规则，切勿绕行海外节点。",
                    "关闭套娃后点击下方「按同参数复测对比」确认速度与延迟恢复。"
                ],
                highlightAlert: true
            ))
        case .localTun:
            sections.append(OptimizationActionSection(
                categoryTitle: "1. 代理与分流专项（本机 TUN / 代理模式）",
                subtitle: "减少虚拟网卡转发与规则误判损耗",
                domain: .proxyLayer,
                actions: [
                    "确认上游路由器未同时开启透明代理（避免套娃）。",
                    "核查分流规则，确保国内常用域名与 223.5.5.5 / 119.29.29.29 走 DIRECT 直连，避免国内视频流绕道。",
                    "如需准确测量宽带物理极限，建议临时关闭本机代理复测一次。"
                ],
                highlightAlert: false
            ))
        case .softRouterTransparent:
            sections.append(OptimizationActionSection(
                categoryTitle: "1. 代理与分流专项（软路由 / 旁路由透明代理）",
                subtitle: "排查软路由 CPU、非对称路由与多层 DNS 转发链",
                domain: .proxyLayer,
                actions: [
                    "满载测速时登录软路由查看 top/htop 的 CPU 软中断 (si%)，确认未触及软路由加解密性能上限。",
                    "旁路由架构需确认主路由 DHCP 下发网关一致，并在旁路由核查动态伪装与 ICMP 重定向问题。",
                    "精简 OpenClash/PassWall + MosDNS + AdGuardHome 串联层数（建议不超过两层并开启乐观缓存）。"
                ],
                highlightAlert: false
            ))
        case .noProxy:
            sections.append(OptimizationActionSection(
                categoryTitle: "1. 代理状态（物理直连）",
                subtitle: "无代理干扰，实测数据直接反映物理 Wi-Fi 与宽带质量",
                domain: .proxyLayer,
                actions: ["当前为纯净直连状态，可直接按下方 Wi-Fi、DNS 与宽带建议逐项优化。"],
                highlightAlert: false
            ))
        }

        var localActs: [String] = []
        if let fastIp = dns.fastestPublicIp, fastIp != dns.activeDnsIp {
            localActs.append("一键原生切换加密 DNS：通过本 App 生成并安装 \(dns.fastestPublicLabel ?? fastIp) (\(dns.fastestPublicMs ?? 0) ms) 的 iOS 加密 DNS 描述文件（免 VPN 图标、永久生效）。")
        }
        if idle.backgroundTrafficWarning {
            localActs.append("检测到空闲期背景流量约 \(Int(idle.idleBackgroundKbps.rounded())) KB/s，游戏或复测前建议暂停 iCloud 备份与 App Store 更新。")
        }
        localActs.append("在 iOS 设置 -> 无线局域网 -> 当前 Wi-Fi 详情中，按需关闭「低数据模式」和「限制 IP 地址跟踪」以排查第三方测速/局域网访问异常。")
        sections.append(OptimizationActionSection(
            categoryTitle: "2. iPhone 本地快速优化",
            subtitle: "无需改动硬件即可生效的终端设置",
            domain: .localDevice,
            actions: localActs,
            highlightAlert: false
        ))

        sections.append(OptimizationActionSection(
            categoryTitle: "3. 路由器与无线射频优化",
            subtitle: "解决物理层卡顿、降速与断流的核心设置",
            domain: .wifiRf,
            actions: [
                "信道规范（中国大陆无 6 GHz）：2.4 GHz 严格只选 1 / 6 / 11；5 GHz 固定在非 DFS 信道（36/40/44/48 或 149/153/157/161），避开 52–144 雷达退避信道。",
                "在 5 GHz 频段解锁 80 MHz（干扰少且设备支持 Wi-Fi 6/6E 可选 160 MHz），开启 802.11ax (Wi-Fi 6)、OFDMA 与 WMM。",
                "评估「双频合一 (Smart Connect)」与 Mesh 漫游阈值：若走动时容易掉回 2.4 GHz 或断流，建议拆分独立 5G SSID 并关闭闲置访客 Wi-Fi。"
            ],
            highlightAlert: false
        ))

        var accessActs: [String] = []
        if idle.doubleNatDetected {
            accessActs.append("光纤宽带 (FTTH) 光猫改桥接：前 5 跳检测到两层私网 IP（双重 NAT），建议将光猫改桥接由主路由/软路由拨号，并关闭光猫自带 Wi-Fi。")
        } else {
            accessActs.append("光纤宽带自查：确认光猫处于桥接模式且关闭光猫无线；若外网丢包，检查光猫接收光功率（正常 -8 ~ -25 dBm）。")
        }
        if load.grade == .c || load.grade == .d || load.grade == .f {
            let dlCap = max(10, Int((load.downloadMbps * 0.90).rounded()))
            let ulCap = max(5, Int((load.uploadMbps * 0.88).rounded()))
            accessActs.append("开启 SQM / QoS 治理缓冲膨胀（当前 \(load.grade.rawValue)）：在主路由/OpenWrt 开启 CAKE 或 fq_codel，下行限速设为 ~\(dlCap) Mbps、上行 ~\(ulCap) Mbps，满载延迟可立即大幅下降。")
        } else {
            accessActs.append("当前缓冲膨胀等级 \(load.grade.rawValue)，满载队列控制良好；如有线宽带 (DOCSIS) 间歇掉线，请核查调制解调器信噪比与不可纠正错误。")
        }
        sections.append(OptimizationActionSection(
            categoryTitle: "4. 接入层、光猫与缓冲膨胀治理",
            subtitle: "光纤/宽带稳定性与防满载跳 Ping",
            domain: .broadbandAccess,
            actions: accessActs,
            highlightAlert: false
        ))

        return sections
    }

    static func buildTopologyGuide(
        topology: NetworkTopologyOption,
        brand: RouterBrandOption,
        report: FullDiagnosticReport
    ) -> [String] {
        let fastDns = report.dnsBenchmarkReport.fastestPublicIp ?? "223.5.5.5"
        var steps: [String] = []

        switch topology {
        case .singleRouter:
            steps.append("【拓扑】单路由器：光猫改桥接并关闭光猫 Wi-Fi，由主路由唯一负责 PPPoE 拨号、DHCP 和 NAT。")
        case .softRouterAp:
            steps.append("【拓扑】软路由 + AP：无线路由切换为「AP 有线中继模式」（关闭二级 DHCP/NAT），软路由统一负责拨号、SQM 与透明代理。")
        case .sideRouter:
            steps.append("【拓扑】旁路由 + 主路由：旁路由关闭 DHCP 并检查动态伪装/非对称路由；连接家里 Wi-Fi 时务必关闭 iPhone 本地代理防套娃。")
        case .meshSystem:
            steps.append("【拓扑】Mesh 多节点：优先有线回程；无线回程节点间信号应优于 -65 dBm，避免双频合一反复将手机踢到 2.4 GHz。")
        }

        switch brand {
        case .openwrt:
            steps.append("【OpenWrt / iStoreOS】网络 -> 无线 -> 5GHz：国家代码选 CN，信道固定 149（或 36/44 非 DFS），频宽 80/160MHz，开启 WMM。")
            steps.append("【OpenWrt SQM】网络 -> SQM QoS：勾选启用，队列选 cake / piece_of_cake.qos，填实测上下行带宽的 90%。")
        case .asusMerlin:
            steps.append("【华硕 / 梅林】无线网络 -> 一般设置：按需关闭 Smart Connect；2.4G 固定 1/6/11 (20MHz)，5G 固定 149 (80/160MHz) 并取消「自动包含 DFS」。")
            steps.append("【华硕 DNS/QoS】LAN -> DHCP DNS 填 \(fastDns)；开启 Adaptive QoS 或 Cake QoS 治理缓冲膨胀。")
        case .xiaomi:
            steps.append("【小米 / 红米】常用设置 -> Wi-Fi 设置：建议拆分独立 5G，信道手动改 149 或 36，频宽选 80/160MHz，开启 Wi-Fi 6。")
            steps.append("【小米 DNS/QoS】上网设置手动 DNS 填 \(fastDns)；高级设置开启 QoS 智能限速并录入实测带宽。")
        case .tplink:
            steps.append("【TP-Link】无线设置：2.4G 固定 1/6/11 (20MHz)，5G 固定 149 (80MHz)，开启 OFDMA 与 MU-MIMO，关闭闲置访客 Wi-Fi。")
            steps.append("【TP-Link DNS】上网设置 -> 高级设置 -> 手动 DNS 填入 \(fastDns)。")
        case .huawei:
            steps.append("【华为路由】智慧生活 App -> Wi-Fi 高级设置：按需关闭双频优选测试纯 5G，固定 5G 非 DFS 信道并开启游戏加速 QoS。")
        case .ikuaiOpenwrt:
            steps.append("【爱快主路由】流控分流 -> 开启智能流控防止满载卡顿；确认 DHCP 网关/DNS 指向一致。")
            steps.append("【OpenWrt 旁路由】关闭 LAN DHCP，精简 OpenClash + MosDNS 多层转发链。")
        case .other:
            steps.append("【通用路由器】2.4G 固定 1/6/11 (20MHz)，5G 固定 36/44/149 (80/160MHz)，DNS 填 \(fastDns)，满载卡顿开启 QoS/SQM。")
        }

        steps.append("【复测验证】完成调整后保持相同位置与代理状态，点击下方「按同参数复测生成对比表」检验提升！")
        return steps
    }

    static func toSnapshot(_ report: FullDiagnosticReport) -> BaselineSnapshot {
        let worstLoaded = [report.throughputReport.loadedDownloadRttMs, report.throughputReport.loadedUploadRttMs].compactMap { $0 }.max()
        let activeDnsMs = report.dnsBenchmarkReport.entries.first(where: { $0.isCurrentActive })?.uncachedLatencyMs
        return BaselineSnapshot(
            timestamp: report.timestamp,
            proxyMode: report.proxyReport.proxyMode,
            primaryTargetIp: report.idleStabilityReport.primaryPublicPing?.targetIp ?? "223.5.5.5",
            gatewayAvgMs: report.idleStabilityReport.gatewayPing?.avgMs,
            gatewayLossPercent: report.idleStabilityReport.gatewayPing?.lossPercent ?? 0,
            publicAvgMs: report.idleStabilityReport.primaryPublicPing?.avgMs,
            publicJitterMs: report.idleStabilityReport.primaryPublicPing?.jitterMs,
            publicLossPercent: report.idleStabilityReport.primaryPublicPing?.lossPercent ?? 0,
            activeDnsUncachedMs: activeDnsMs,
            downloadMbps: report.throughputReport.downloadMbps,
            uploadMbps: report.throughputReport.uploadMbps,
            loadedRttMs: worstLoaded,
            bufferbloatGrade: report.throughputReport.grade,
            responsivenessRpm: report.throughputReport.responsivenessRpm
        )
    }

    static func compareBaselines(before: BaselineSnapshot, after: BaselineSnapshot) -> BaselineComparisonResult {
        let proxyMatched = before.proxyMode == after.proxyMode
        let targetMatched = before.primaryTargetIp == after.primaryTargetIp
        var warns: [String] = []
        if !proxyMatched { warns.append("代理模式已变化（\(before.proxyMode.shortLabel) -> \(after.proxyMode.shortLabel)）") }
        if !targetMatched { warns.append("公网目标 IP 不同（\(before.primaryTargetIp) vs \(after.primaryTargetIp)）") }

        let rows: [ComparisonMetricRow] = [
            diffRow("网关空闲延迟", before.gatewayAvgMs, after.gatewayAvgMs, "ms", higherIsBetter: false),
            diffRow("公网空闲延迟", before.publicAvgMs, after.publicAvgMs, "ms", higherIsBetter: false),
            diffRow("公网抖动 (Jitter)", before.publicJitterMs, after.publicJitterMs, "ms", higherIsBetter: false),
            diffRow("公网丢包率", before.publicLossPercent, after.publicLossPercent, "%", higherIsBetter: false),
            diffRow("DNS 未缓存耗时", before.activeDnsUncachedMs.map(Double.init), after.activeDnsUncachedMs.map(Double.init), "ms", higherIsBetter: false),
            diffRow("下行吞吐量", before.downloadMbps, after.downloadMbps, "Mbps", higherIsBetter: true),
            diffRow("上行吞吐量", before.uploadMbps, after.uploadMbps, "Mbps", higherIsBetter: true),
            diffRow("满载延迟 (Loaded)", before.loadedRttMs, after.loadedRttMs, "ms", higherIsBetter: false),
            ComparisonMetricRow(
                metricName: "缓冲膨胀评级",
                beforeValue: before.bufferbloatGrade.rawValue,
                afterValue: after.bufferbloatGrade.rawValue,
                deltaLabel: "\(before.bufferbloatGrade.rawValue) -> \(after.bufferbloatGrade.rawValue)",
                improved: (before.bufferbloatGrade == after.bufferbloatGrade || before.bufferbloatGrade == .unknown || after.bufferbloatGrade == .unknown)
                    ? nil
                    : (after.bufferbloatGrade.rankOrder < before.bufferbloatGrade.rankOrder)
            )
        ]

        return BaselineComparisonResult(
            before: before,
            after: after,
            proxyModeMatched: proxyMatched,
            targetIpMatched: targetMatched,
            warningNote: warns.isEmpty ? nil : warns.joined(separator: "；"),
            rows: rows
        )
    }

    private static func diffRow(_ name: String, _ b: Double?, _ a: Double?, _ unit: String, higherIsBetter: Bool) -> ComparisonMetricRow {
        guard let bv = b, let av = a else {
            return ComparisonMetricRow(
                metricName: name,
                beforeValue: b.map { String(format: "%.1f %@", $0, unit) } ?? "--",
                afterValue: a.map { String(format: "%.1f %@", $0, unit) } ?? "--",
                deltaLabel: "--",
                improved: nil
            )
        }
        let diff = av - bv
        let pct = bv > 0.01 ? (diff * 100.0 / bv) : 0
        let sign = diff > 0 ? "+" : ""
        let improved: Bool? = abs(diff) < 0.3 ? nil : (higherIsBetter ? diff > 0 : diff < 0)
        let delta = abs(diff) < 0.3 ? "持平" : String(format: "%@%.1f %@ (%@%d%%)", sign, diff, unit, sign, Int(pct.rounded()))
        return ComparisonMetricRow(
            metricName: name,
            beforeValue: String(format: "%.1f %@", bv, unit),
            afterValue: String(format: "%.1f %@", av, unit),
            deltaLabel: delta,
            improved: improved
        )
    }

    static func saveBaseline(_ snap: BaselineSnapshot) {
        if let data = try? JSONEncoder().encode(snap) {
            UserDefaults.standard.set(data, forKey: baselineKey)
        }
    }

    static func loadBaseline() -> BaselineSnapshot? {
        guard let data = UserDefaults.standard.data(forKey: baselineKey) else { return nil }
        return try? JSONDecoder().decode(BaselineSnapshot.self, from: data)
    }

    static func clearBaseline() {
        UserDefaults.standard.removeObject(forKey: baselineKey)
    }

    private static func fmtMs(_ v: Double?) -> String {
        guard let v else { return "--" }
        return String(format: "%.1f ms", v)
    }

    private static func fmtPct(_ v: Double) -> String {
        String(format: "%.1f%%", v)
    }
}

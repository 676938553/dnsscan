import SwiftUI

struct DeepDiagnosticsView: View {
    @ObservedObject var viewModel: NetPulseViewModel
    @State private var checkedSteps: Set<Int> = []

    var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 12) {
                controlCard

                if let report = viewModel.latestDiagnosticReport {
                    if let warn = report.proxyReport.warningBanner {
                        proxyAlertCard(report.proxyReport, message: warn)
                    }
                    if let cmp = viewModel.baselineComparison {
                        comparisonCard(cmp)
                    }
                    baselineSummaryCard(report)
                    bottlenecksCard(report)
                    tracerouteAndDnsCard(report)
                    stratifiedPlanCard(report)
                    topologyGuideCard(report)
                } else if !viewModel.isDiagnosticRunning {
                    introCard
                }
            }
            .padding(.bottom, 28)
        }
    }

    private var controlCard: some View {
        let p = viewModel.diagnosticProgress
        return GlassPanel(borderColor: viewModel.isDiagnosticRunning ? NPColors.cyan : NPColors.glassBorderBright) {
            HStack {
                HStack(spacing: 8) {
                    Image(systemName: "waveform.path.ecg")
                        .foregroundColor(NPColors.cyan)
                        .font(.system(size: 18, weight: .semibold))
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Wi-Fi & 家庭网络深度诊断")
                            .font(.system(size: 14.5, weight: .semibold))
                            .foregroundColor(NPColors.textPrimary)
                        Text(viewModel.isDiagnosticRunning ? p.stage.title : "严格顺序 · 零负载污染 · 代理/物理分离")
                            .font(.system(size: 10.5, design: .monospaced))
                            .foregroundColor(viewModel.isDiagnosticRunning ? NPColors.cyan : NPColors.textSecondary)
                    }
                }
                Spacer()
                StatusPillBadge(
                    text: viewModel.isDiagnosticRunning ? "\(Int(p.fraction * 100))%" : (viewModel.savedBaseline != nil ? "已存基准" : "就绪"),
                    accent: viewModel.isDiagnosticRunning ? NPColors.cyan : (viewModel.savedBaseline != nil ? NPColors.emerald : NPColors.textSecondary)
                )
            }

            if viewModel.isDiagnosticRunning || p.stage == .completed {
                ProgressView(value: p.fraction)
                    .tint(p.stage == .completed ? NPColors.emerald : NPColors.cyan)
                    .padding(.top, 10)
                Text(p.detail)
                    .font(.system(size: 11.5))
                    .foregroundColor(NPColors.textPrimary.opacity(0.9))
                    .padding(.top, 6)

                HStack {
                    ForEach(Array(["代理", "链路", "逐跳", "DNS", "满载"].enumerated()), id: \.offset) { idx, lbl in
                        let stepNum = idx + 1
                        let done = p.stage.rawValue > stepNum || p.stage == .completed
                        let active = p.stage.rawValue == stepNum && viewModel.isDiagnosticRunning
                        Text(done ? "✓\(lbl)" : "\(stepNum).\(lbl)")
                            .font(.system(size: 10.5, weight: (done || active) ? .bold : .regular, design: .monospaced))
                            .foregroundColor(done ? NPColors.emerald : (active ? NPColors.cyan : NPColors.textMuted))
                        if idx < 4 { Spacer() }
                    }
                }
                .padding(.top, 6)
            }

            HStack(spacing: 8) {
                Button {
                    viewModel.startDeepDiagnostic(isRetest: false)
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "bolt.fill")
                        Text(viewModel.isDiagnosticRunning ? "诊断执行中..." : "全链路深度诊断")
                            .fontWeight(.bold)
                    }
                    .font(.system(size: 12.5))
                    .foregroundColor(NPColors.bgVoid)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 10)
                    .background(viewModel.isDiagnosticRunning ? NPColors.cyan.opacity(0.5) : NPColors.cyan)
                    .clipShape(RoundedRectangle(cornerRadius: 11))
                }
                .disabled(viewModel.isDiagnosticRunning)

                if viewModel.savedBaseline != nil {
                    Button {
                        viewModel.startDeepDiagnostic(isRetest: true)
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "arrow.left.arrow.right")
                            Text("同参复测对比").fontWeight(.semibold)
                        }
                        .font(.system(size: 12))
                        .foregroundColor(NPColors.emerald)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(NPColors.emerald.opacity(0.14))
                        .clipShape(RoundedRectangle(cornerRadius: 11))
                        .overlay(RoundedRectangle(cornerRadius: 11).stroke(NPColors.emerald.opacity(0.65), lineWidth: 1))
                    }
                    .disabled(viewModel.isDiagnosticRunning)
                }
            }
            .padding(.top, 10)
        }
    }

    private var introCard: some View {
        GlassPanel {
            Text("严格顺序 4 阶段家庭网络诊断（iOS 深度版）")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(NPColors.cyan)
            Text("诊断期间自动暂停后台探针，杜绝吞吐测试污染空闲基准，将物理宽带问题与代理/软路由问题完全剥离：")
                .font(.system(size: 11.5))
                .foregroundColor(NPColors.textSecondary)
                .padding(.top, 4)

            VStack(alignment: .leading, spacing: 5) {
                Text("• 前置：识别 utun 本机代理、软路由透明代理 (198.18.x.x Fake-IP / 国内外分流) 与双重代理套娃标红预警")
                Text("• 阶段 1–2：原生非特权 ICMP 30 包网关 + 纯 IP 公网 Ping、前 5 跳 TTL 追踪识别光猫双重 NAT 与后台流量")
                Text("• 阶段 3：未缓存随机子域 DNS 对比，排查 OpenClash/MosDNS 多层转发臃肿")
                Text("• 阶段 4：满载上下行测速 + 同步满载延迟评测 Bufferbloat (A+~F) 与 RPM，支持优化前后同参对比表")
            }
            .font(.system(size: 11.5))
            .foregroundColor(NPColors.textPrimary.opacity(0.9))
            .padding(.top, 8)
        }
    }

    private func proxyAlertCard(_ proxy: ProxyEnvironmentReport, message: String) -> some View {
        let accent = proxy.proxyMode == .doubleProxy ? NPColors.coral : NPColors.amber
        return GlassPanel(borderColor: accent, backgroundColor: accent.opacity(0.14)) {
            HStack(alignment: .top, spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundColor(accent)
                    .font(.system(size: 18))
                VStack(alignment: .leading, spacing: 4) {
                    Text(proxy.proxyMode.title)
                        .font(.system(size: 13.5, weight: .bold))
                        .foregroundColor(accent)
                    Text(message)
                        .font(.system(size: 11.5))
                        .foregroundColor(NPColors.textPrimary)
                }
            }
        }
    }

    private func baselineSummaryCard(_ report: FullDiagnosticReport) -> some View {
        let proxy = report.proxyReport
        let idle = report.idleStabilityReport
        let load = report.throughputReport
        let activeDnsMs = report.dnsBenchmarkReport.entries.first(where: { $0.isCurrentActive })?.uncachedLatencyMs
        let worstLoaded = [load.loadedDownloadRttMs, load.loadedUploadRttMs].compactMap { $0 }.max()

        return GlassPanel {
            HStack {
                Text("基准摘要")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(NPColors.textPrimary)
                Spacer()
                StatusPillBadge(text: proxy.proxyMode.shortLabel, accent: proxy.proxyMode.isAlert ? NPColors.coral : NPColors.cyan)
                Button(viewModel.savedBaseline != nil ? "更新基准" : "锁定基准") {
                    viewModel.lockCurrentAsBaseline()
                }
                .font(.system(size: 10.5, weight: .semibold))
                .foregroundColor(NPColors.cyan)
                .padding(.horizontal, 8)
                .padding(.vertical, 4)
                .background(NPColors.bgDeep)
                .clipShape(RoundedRectangle(cornerRadius: 7))
                .overlay(RoundedRectangle(cornerRadius: 7).stroke(NPColors.glassBorderBright, lineWidth: 1))
            }

            Text("\(proxy.osInfo) · \(proxy.regionLabel)")
                .font(.system(size: 10.5, design: .monospaced))
                .foregroundColor(NPColors.textSecondary)
                .padding(.top, 5)

            if proxy.domesticExitIp != nil || proxy.overseasExitIp != nil {
                Text("国内出口: \(proxy.domesticExitIp ?? "--") (\(proxy.domesticExitLocation ?? "--")) | 海外: \(proxy.overseasExitIp ?? "--") (\(proxy.overseasExitLocation ?? "--"))")
                    .font(.system(size: 10, design: .monospaced))
                    .foregroundColor(proxy.splitRoutingDetected ? NPColors.violet : NPColors.textSecondary)
                    .padding(.top, 3)
            }

            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    metricTile("下行 / 上行吞吐", String(format: "%.1f / %.1f", load.downloadMbps, load.uploadMbps), "Mbps", NPColors.cyan)
                    metricTile("缓冲膨胀 / RPM", "\(load.grade.rawValue) · \(load.responsivenessRpm.map(String.init) ?? "--")", "满载 \(fmtMs(worstLoaded))", NPColors.grade(load.grade))
                }
                HStack(spacing: 8) {
                    metricTile("网关空闲 (30包)", fmtMs(idle.gatewayPing?.avgMs), String(format: "丢包 %.1f%% · 抖动 %@", idle.gatewayPing?.lossPercent ?? 0, fmtMs(idle.gatewayPing?.jitterMs)), (idle.gatewayPing?.lossPercent ?? 0) > 1 ? NPColors.coral : NPColors.emerald)
                    metricTile("公网直连纯IP", fmtMs(idle.primaryPublicPing?.avgMs), "\(idle.primaryPublicPing?.targetIp ?? "--") · 丢包 \(String(format: "%.1f%%", idle.primaryPublicPing?.lossPercent ?? 0))", (idle.primaryPublicPing?.lossPercent ?? 0) > 1 ? NPColors.coral : NPColors.cyan)
                }
                HStack(spacing: 8) {
                    metricTile("本地网络接口", "\(report.wifiLinkReport.transportLabel) (\(report.wifiLinkReport.interfaceName))", "IPv4 \(report.wifiLinkReport.localIpv4)", NPColors.emerald)
                    metricTile("DNS 未缓存耗时", "\(activeDnsMs.map(String.init) ?? "--") ms", "最快公网 \(report.dnsBenchmarkReport.fastestPublicMs.map(String.init) ?? "--") ms", report.dnsBenchmarkReport.hasChainBloatSuspected ? NPColors.amber : NPColors.emerald)
                }
            }
            .padding(.top, 8)

            Text("瓶颈归因：\(load.bottleneckAttribution)")
                .font(.system(size: 11.5))
                .foregroundColor(NPColors.textPrimary.opacity(0.92))
                .padding(.top, 8)

            Text(report.wifiLinkReport.iosSandboxNote)
                .font(.system(size: 10))
                .foregroundColor(NPColors.textMuted)
                .padding(.top, 4)
        }
    }

    private func metricTile(_ label: String, _ value: String, _ sub: String, _ accent: Color) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(label)
                .font(.system(size: 10))
                .foregroundColor(NPColors.textSecondary)
                .lineLimit(1)
            Text(value)
                .font(.system(size: 14, weight: .bold, design: .monospaced))
                .foregroundColor(accent)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            Text(sub)
                .font(.system(size: 9.5))
                .foregroundColor(NPColors.textMuted)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(NPColors.bgDeep.opacity(0.85))
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(accent.opacity(0.32), lineWidth: 1))
    }

    private func bottlenecksCard(_ report: FullDiagnosticReport) -> some View {
        GlassPanel {
            HStack {
                Text("核心瓶颈排行（按真实体验影响）")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(NPColors.textPrimary)
                Spacer()
                StatusPillBadge(text: "\(report.bottlenecks.count) 项发现", accent: NPColors.cyan)
            }
            ForEach(report.bottlenecks) { b in
                let col = NPColors.severity(b.severity)
                Divider().overlay(NPColors.glassBorder.opacity(0.5)).padding(.vertical, 6)
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text("\(b.rank)")
                            .font(.system(size: 10.5, weight: .bold, design: .monospaced))
                            .foregroundColor(col)
                            .frame(width: 20, height: 20)
                            .background(col.opacity(0.18))
                            .clipShape(Circle())
                            .overlay(Circle().stroke(col, lineWidth: 1))
                        Text(b.title)
                            .font(.system(size: 13.5, weight: .semibold))
                            .foregroundColor(NPColors.textPrimary)
                    }
                    HStack(spacing: 6) {
                        StatusPillBadge(text: b.domain.rawValue, accent: NPColors.violet)
                        StatusPillBadge(text: b.severity.rawValue, accent: col)
                    }
                    Text(b.impactSummary)
                        .font(.system(size: 11.5))
                        .foregroundColor(NPColors.textPrimary.opacity(0.9))
                    Text("实测依据：\(b.measuredEvidence)")
                        .font(.system(size: 10.5, design: .monospaced))
                        .foregroundColor(NPColors.textSecondary)
                }
            }
        }
    }

    private func tracerouteAndDnsCard(_ report: FullDiagnosticReport) -> some View {
        let idle = report.idleStabilityReport
        let dns = report.dnsBenchmarkReport
        let maxDns = max(30, dns.entries.compactMap { $0.uncachedLatencyMs }.max() ?? 100)

        return GlassPanel {
            Text("阶段 2 · 前 5 跳路由追踪")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(NPColors.textPrimary)

            if idle.doubleNatDetected {
                StatusPillBadge(text: "⚠ 连续两层私网 IP（疑似光猫未桥接 / 双重 NAT）", accent: NPColors.amber)
                    .padding(.top, 4)
            }

            VStack(spacing: 4) {
                ForEach(idle.tracerouteHops) { hop in
                    HStack(spacing: 6) {
                        Text("H\(hop.ttl)")
                            .font(.system(size: 11, weight: .bold, design: .monospaced))
                            .foregroundColor(NPColors.cyan)
                            .frame(width: 24, alignment: .leading)
                        Text(hop.ip)
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(NPColors.textPrimary)
                            .frame(width: 106, alignment: .leading)
                        Text(hop.classification)
                            .font(.system(size: 10.5))
                            .foregroundColor(hop.isPrivateLan ? NPColors.emerald : NPColors.textSecondary)
                            .lineLimit(1)
                        Spacer()
                        Text(fmtMs(hop.rttMs))
                            .font(.system(size: 11, design: .monospaced))
                            .foregroundColor(NPColors.textPrimary)
                    }
                }
            }
            .padding(.top, 6)

            Divider().overlay(NPColors.glassBorder.opacity(0.6)).padding(.vertical, 10)

            HStack {
                Text("阶段 3 · 未缓存 DNS 解析对比")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(NPColors.textPrimary)
                Spacer()
                if let fastIp = dns.fastestPublicIp {
                    Button("切换最快 \(fastIp)") {
                        if let match = viewModel.dnsServers.first(where: { $0.primaryIp == fastIp }) ?? ChinaCityCatalog.matchKnownDnsByIp(fastIp) {
                            viewModel.prepareDnsSwitch(match)
                        }
                    }
                    .font(.system(size: 10.5, weight: .semibold))
                    .foregroundColor(NPColors.emerald)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 4)
                    .background(NPColors.emerald.opacity(0.16))
                    .clipShape(RoundedRectangle(cornerRadius: 7))
                }
            }

            Text("生效模式：\(dns.activeDnsModeDescription)")
                .font(.system(size: 10.5, design: .monospaced))
                .foregroundColor(NPColors.cyan)
                .padding(.top, 4)

            VStack(spacing: 6) {
                ForEach(dns.entries) { e in
                    let ms = e.uncachedLatencyMs
                    let ratio = ms.map { min(1.0, max(0.08, Double($0) / Double(maxDns))) } ?? 0
                    let barColor: Color = ms == nil ? NPColors.coral : (e.isFakeIp ? NPColors.violet : (ms! <= 35 ? NPColors.emerald : (ms! <= 80 ? NPColors.cyan : NPColors.amber)))
                    VStack(spacing: 3) {
                        HStack {
                            Text("\(e.label) (\(e.serverIp))\(e.isFakeIp ? " [Fake-IP]" : "")")
                                .font(.system(size: 11, weight: e.isCurrentActive ? .bold : .regular))
                                .foregroundColor(e.isCurrentActive ? NPColors.cyan : NPColors.textPrimary)
                            Spacer()
                            Text(ms.map { "\($0) ms" } ?? "超时")
                                .font(.system(size: 11, weight: .bold, design: .monospaced))
                                .foregroundColor(barColor)
                        }
                        GeometryReader { geo in
                            ZStack(alignment: .leading) {
                                Capsule().fill(NPColors.bgDeep)
                                Capsule().fill(barColor).frame(width: geo.size.width * ratio)
                            }
                        }
                        .frame(height: 5)
                    }
                }
            }
            .padding(.top, 6)
        }
    }

    private func stratifiedPlanCard(_ report: FullDiagnosticReport) -> some View {
        GlassPanel {
            Text("分层优化方案（物理层与代理层解耦）")
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(NPColors.emerald)
            VStack(spacing: 10) {
                ForEach(report.stratifiedPlan) { sec in
                    VStack(alignment: .leading, spacing: 4) {
                        Text(sec.categoryTitle)
                            .font(.system(size: 12.5, weight: .bold))
                            .foregroundColor(sec.highlightAlert ? NPColors.coral : NPColors.cyan)
                        Text(sec.subtitle)
                            .font(.system(size: 10.5))
                            .foregroundColor(NPColors.textSecondary)
                        ForEach(sec.actions, id: \.self) { act in
                            Text("▸ \(act)")
                                .font(.system(size: 11.5))
                                .foregroundColor(NPColors.textPrimary)
                                .padding(.top, 2)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(10)
                    .background(sec.highlightAlert ? NPColors.coral.opacity(0.11) : NPColors.bgDeep.opacity(0.75))
                    .clipShape(RoundedRectangle(cornerRadius: 11))
                    .overlay(RoundedRectangle(cornerRadius: 11).stroke((sec.highlightAlert ? NPColors.coral : NPColors.glassBorder).opacity(0.75), lineWidth: 1))
                }
            }
            .padding(.top, 8)
        }
    }

    private func topologyGuideCard(_ report: FullDiagnosticReport) -> some View {
        let steps = DiagnosticAnalyzer.buildTopologyGuide(
            topology: viewModel.selectedTopology,
            brand: viewModel.selectedRouterBrand,
            report: report
        )
        return GlassPanel(borderColor: NPColors.cyan.opacity(0.65)) {
            HStack(spacing: 6) {
                Image(systemName: "wifi.router.fill").foregroundColor(NPColors.cyan)
                Text("下一步交互引导 · 精准路由点击清单")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundColor(NPColors.textPrimary)
            }
            Text("选择家庭拓扑与路由器固件，逐项勾选完成优化：")
                .font(.system(size: 11.5))
                .foregroundColor(NPColors.textSecondary)
                .padding(.top, 3)

            Text("1) 家庭网络拓扑").font(.system(size: 10.5, design: .monospaced)).foregroundColor(NPColors.cyan).padding(.top, 8)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(NetworkTopologyOption.allCases) { opt in
                        let sel = opt == viewModel.selectedTopology
                        Text(opt.rawValue)
                            .font(.system(size: 11.5, weight: sel ? .bold : .regular))
                            .foregroundColor(sel ? NPColors.cyan : NPColors.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(sel ? NPColors.cyan.opacity(0.2) : NPColors.bgDeep)
                            .clipShape(RoundedRectangle(cornerRadius: 9))
                            .overlay(RoundedRectangle(cornerRadius: 9).stroke(sel ? NPColors.cyan : NPColors.glassBorder, lineWidth: 1))
                            .onTapGesture {
                                viewModel.selectedTopology = opt
                                checkedSteps.removeAll()
                            }
                    }
                }
            }
            .padding(.top, 4)

            Text("2) 主路由 / 软路由系统").font(.system(size: 10.5, design: .monospaced)).foregroundColor(NPColors.cyan).padding(.top, 8)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(RouterBrandOption.allCases) { brand in
                        let sel = brand == viewModel.selectedRouterBrand
                        Text(brand.rawValue)
                            .font(.system(size: 11.5, weight: sel ? .bold : .regular))
                            .foregroundColor(sel ? NPColors.emerald : NPColors.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(sel ? NPColors.emerald.opacity(0.2) : NPColors.bgDeep)
                            .clipShape(RoundedRectangle(cornerRadius: 9))
                            .overlay(RoundedRectangle(cornerRadius: 9).stroke(sel ? NPColors.emerald : NPColors.glassBorder, lineWidth: 1))
                            .onTapGesture {
                                viewModel.selectedRouterBrand = brand
                                checkedSteps.removeAll()
                            }
                    }
                }
            }
            .padding(.top, 4)

            VStack(spacing: 6) {
                ForEach(Array(steps.enumerated()), id: \.offset) { idx, txt in
                    let done = checkedSteps.contains(idx)
                    HStack(alignment: .top, spacing: 8) {
                        Image(systemName: done ? "checkmark.circle.fill" : "circle")
                            .foregroundColor(done ? NPColors.emerald : NPColors.textMuted)
                            .font(.system(size: 15))
                            .padding(.top, 1)
                        Text(txt)
                            .font(.system(size: 11.5))
                            .foregroundColor(done ? NPColors.textSecondary : NPColors.textPrimary)
                        Spacer(minLength: 0)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 8)
                    .background(done ? NPColors.emerald.opacity(0.10) : NPColors.bgDeep.opacity(0.65))
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                    .onTapGesture {
                        if done { checkedSteps.remove(idx) } else { checkedSteps.insert(idx) }
                    }
                }
            }
            .padding(.top, 10)

            Button {
                viewModel.startDeepDiagnostic(isRetest: true)
            } label: {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.left.arrow.right")
                    Text("我已完成调整 · 按同参数复测生成对比表").fontWeight(.bold)
                }
                .font(.system(size: 12.5))
                .foregroundColor(NPColors.bgVoid)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 11)
                .background(NPColors.emerald)
                .clipShape(RoundedRectangle(cornerRadius: 11))
            }
            .disabled(viewModel.isDiagnosticRunning)
            .padding(.top, 10)
        }
    }

    private func comparisonCard(_ cmp: BaselineComparisonResult) -> some View {
        GlassPanel(borderColor: NPColors.emerald) {
            HStack {
                HStack(spacing: 6) {
                    Image(systemName: "arrow.left.arrow.right").foregroundColor(NPColors.emerald)
                    Text("优化前 vs. 优化后 基准对比表")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundColor(NPColors.emerald)
                }
                Spacer()
                Button("清除") { viewModel.clearSavedBaseline() }
                    .font(.system(size: 11))
                    .foregroundColor(NPColors.textMuted)
            }

            if let warn = cmp.warningNote {
                Text("⚠ \(warn)")
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundColor(NPColors.amber)
                    .padding(.top, 4)
            } else {
                Text("✓ 已校验：优化前后代理模式（\(cmp.after.proxyMode.shortLabel)）与目标节点（\(cmp.after.primaryTargetIp)）一致")
                    .font(.system(size: 10.5, design: .monospaced))
                    .foregroundColor(NPColors.emerald)
                    .padding(.top, 4)
            }

            VStack(spacing: 5) {
                HStack {
                    Text("指标").frame(maxWidth: .infinity, alignment: .leading)
                    Text("优化前").frame(width: 66, alignment: .trailing)
                    Text("优化后").frame(width: 66, alignment: .trailing)
                    Text("变化").frame(width: 88, alignment: .trailing)
                }
                .font(.system(size: 10))
                .foregroundColor(NPColors.textMuted)
                .padding(.top, 6)

                Divider().overlay(NPColors.glassBorder)

                ForEach(cmp.rows) { row in
                    let col: Color = row.improved == true ? NPColors.emerald : (row.improved == false ? NPColors.coral : NPColors.textSecondary)
                    HStack {
                        Text(row.metricName)
                            .font(.system(size: 11))
                            .foregroundColor(NPColors.textPrimary)
                            .frame(maxWidth: .infinity, alignment: .leading)
                        Text(row.beforeValue)
                            .font(.system(size: 10, design: .monospaced))
                            .foregroundColor(NPColors.textSecondary)
                            .frame(width: 66, alignment: .trailing)
                        Text(row.afterValue)
                            .font(.system(size: 10, weight: .bold, design: .monospaced))
                            .foregroundColor(NPColors.textPrimary)
                            .frame(width: 66, alignment: .trailing)
                        Text(row.deltaLabel)
                            .font(.system(size: 10, weight: .bold, design: .monospaced))
                            .foregroundColor(col)
                            .frame(width: 88, alignment: .trailing)
                    }
                    Divider().overlay(NPColors.glassBorder.opacity(0.35))
                }
            }
        }
    }

    private func fmtMs(_ v: Double?) -> String {
        guard let v else { return "--" }
        return String(format: "%.1f ms", v)
    }
}

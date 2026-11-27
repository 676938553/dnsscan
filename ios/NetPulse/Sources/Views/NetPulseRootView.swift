import SwiftUI
import UIKit

struct NetPulseRootView: View {
    @StateObject private var viewModel = NetPulseViewModel()
    @State private var sheetLevel: Int = 1 // 0 = map showcase, 1 = balanced, 2 = expanded
    @State private var envExpanded: Bool = false
    @State private var showAddDnsSheet: Bool = false
    @State private var showSettingsSheet: Bool = false

    private var sheetFraction: Double {
        if viewModel.activeTab == .diagnostics && sheetLevel < 2 { return 0.78 }
        switch sheetLevel {
        case 0: return 0.24
        case 1: return 0.54
        default: return 0.82
        }
    }

    var body: some View {
        let arcs = viewModel.buildMapArcs()

        GeometryReader { geo in
            ZStack(alignment: .bottom) {
                // 1. FULL-BLEED ANIMATED CHINA VECTOR MAP BACKGROUND
                ChinaNetworkMapView(
                    mapData: viewModel.mapData,
                    environment: viewModel.environment,
                    arcs: arcs,
                    cameraMode: viewModel.mapCameraMode,
                    bottomInsetFraction: sheetFraction
                )
                .ignoresSafeArea()

                // Top scrim for crisp HUD contrast
                VStack {
                    LinearGradient(
                        colors: [NPColors.bgVoid.opacity(0.88), .clear],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .frame(height: 150)
                    .ignoresSafeArea(edges: .top)
                    Spacer()
                }
                .allowsHitTesting(false)

                // 2. TOP FLOATING TELEMETRY HUD
                VStack(spacing: 8) {
                    topHudBar
                    if envExpanded {
                        expandedEnvCard
                            .transition(.opacity.combined(with: .move(edge: .top)))
                    }
                    if let msg = viewModel.statusBannerMessage {
                        statusBanner(msg)
                    }
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.top, 6)

                // 3. FLOATING GLASSMORPHIC BOTTOM DECK
                VStack(spacing: 0) {
                    // Sheet Handle
                    HStack(spacing: 6) {
                        Capsule()
                            .fill(NPColors.glassBorderBright)
                            .frame(width: 38, height: 4)
                        Image(systemName: sheetLevel == 2 ? "chevron.down" : "chevron.up")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundColor(NPColors.textMuted)
                        Text(sheetLevel == 0 ? "展开面板" : (sheetLevel == 1 ? "全屏检视" : "收起看地图"))
                            .font(.system(size: 10))
                            .foregroundColor(NPColors.textMuted)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        withAnimation(.spring(response: 0.36, dampingFraction: 0.84)) {
                            sheetLevel = (sheetLevel + 1) % 3
                        }
                    }

                    tabBar
                        .padding(.bottom, 10)

                    Group {
                        switch viewModel.activeTab {
                        case .overview: overviewTab
                        case .dnsMatrix: dnsMatrixTab
                        case .services: servicesTab
                        case .diagnostics: DeepDiagnosticsView(viewModel: viewModel)
                        }
                    }
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .padding(.horizontal, 14)
                .frame(height: geo.size.height * sheetFraction)
                .background(NPColors.glassSurface)
                .clipShape(RoundedRectangle(cornerRadius: 24, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 24, style: .continuous)
                        .stroke(
                            LinearGradient(
                                colors: [NPColors.cyan.opacity(0.45), NPColors.glassBorder.opacity(0.15)],
                                startPoint: .top,
                                endPoint: .bottom
                            ),
                            lineWidth: 1
                        )
                )
                .animation(.spring(response: 0.36, dampingFraction: 0.85), value: sheetFraction)
            }
        }
        .preferredColorScheme(.dark)
        .sheet(item: $viewModel.pendingInstallServer) { server in
            DnsProfileInstallSheet(
                server: server,
                onInstallSafari: {
                    viewModel.installMobileConfigInSafari(for: server)
                    viewModel.pendingInstallServer = nil
                },
                exportUrl: viewModel.exportMobileConfigFile(for: server),
                onCopyIp: {
                    UIPasteboard.general.string = server.primaryIp
                    viewModel.statusBannerMessage = "已复制 DNS IP: \(server.primaryIp)"
                }
            )
            .presentationDetents([.medium])
        }
        .sheet(isPresented: $showAddDnsSheet) {
            AddCustomDnsSheet { name, ip, doh, city in
                viewModel.addCustomDns(name: name, primaryIp: ip, dohUrl: doh, cityName: city)
            }
            .presentationDetents([.medium])
        }
        .sheet(isPresented: $showSettingsSheet) {
            ProbeSettingsSheet(viewModel: viewModel)
                .presentationDetents([.medium])
        }
    }

    private var topHudBar: some View {
        let env = viewModel.environment
        return HStack(spacing: 10) {
            PulsingDot(
                color: !env.isConnected ? NPColors.coral :
                    (viewModel.activeProfile.isProfileGenerated ? NPColors.emerald :
                        (viewModel.isMonitoringActive ? NPColors.cyan : NPColors.amber))
            )

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 4) {
                    Text("\(env.city) · \(env.publicIp)")
                        .font(.system(size: 13, weight: .bold, design: .monospaced))
                        .foregroundColor(NPColors.textPrimary)
                        .lineLimit(1)
                    Image(systemName: envExpanded ? "chevron.up" : "chevron.down")
                        .font(.system(size: 10, weight: .semibold))
                        .foregroundColor(NPColors.textSecondary)
                }
                Text("\(env.transportType.rawValue) · \(env.isp) · DNS: \(env.activeDnsName)")
                    .font(.system(size: 10.5))
                    .foregroundColor(NPColors.textSecondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .contentShape(Rectangle())
            .onTapGesture {
                withAnimation(.easeInOut(duration: 0.2)) { envExpanded.toggle() }
            }

            Button { viewModel.toggleCameraMode() } label: {
                Image(systemName: viewModel.mapCameraMode == .routeFocus ? "globe.asia.australia.fill" : "location.viewfinder")
                    .foregroundColor(NPColors.cyan)
                    .font(.system(size: 16))
            }
            Button { viewModel.triggerImmediateProbe() } label: {
                Image(systemName: "arrow.clockwise")
                    .foregroundColor(NPColors.textPrimary)
                    .font(.system(size: 15, weight: .semibold))
            }
            Button { showSettingsSheet = true } label: {
                Image(systemName: "slider.horizontal.3")
                    .foregroundColor(NPColors.textSecondary)
                    .font(.system(size: 15))
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 9)
        .background(NPColors.glassSurface)
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).stroke(NPColors.glassBorderBright.opacity(0.75), lineWidth: 1))
    }

    private var expandedEnvCard: some View {
        let env = viewModel.environment
        return GlassPanel(borderColor: NPColors.cyan.opacity(0.55)) {
            HStack {
                Text("当前网络环境详单").font(.system(size: 13.5, weight: .semibold)).foregroundColor(NPColors.cyan)
                Spacer()
                StatusPillBadge(
                    text: env.detectedTunInterfaces.isEmpty ? "物理直连" : "检测到 TUN",
                    accent: env.detectedTunInterfaces.isEmpty ? NPColors.emerald : NPColors.amber
                )
            }
            VStack(spacing: 4) {
                kvRow("公网出口 IP", "\(env.publicIp) (\(env.province) · \(env.city))")
                kvRow("运营商 / 接入", "\(env.isp) · \(env.transportType.rawValue)")
                kvRow("内网 IPv4 / 接口", "\(env.localIpv4) (\(env.interfaceName.isEmpty ? "--" : env.interfaceName))")
                if !env.localIpv6.isEmpty { kvRow("IPv6 地址", env.localIpv6) }
                if !env.gatewayIp.isEmpty { kvRow("默认网关 IP", env.gatewayIp) }
                kvRow("生效 DNS 节点", "\(env.activeDnsName) · \(env.activeDnsIp)")
                kvRow("系统 DNS 列表", env.systemDnsServers.isEmpty ? "--" : env.systemDnsServers.joined(separator: ", "))
                if !env.detectedTunInterfaces.isEmpty {
                    kvRow("虚拟网卡", env.detectedTunInterfaces.joined(separator: ", "))
                }
            }
            .padding(.top, 6)
        }
    }

    private func kvRow(_ k: String, _ v: String) -> some View {
        HStack {
            Text(k).font(.system(size: 11)).foregroundColor(NPColors.textSecondary)
            Spacer()
            Text(v).font(.system(size: 11, design: .monospaced)).foregroundColor(NPColors.textPrimary).lineLimit(1)
        }
    }

    private func statusBanner(_ text: String) -> some View {
        HStack {
            Text(text)
                .font(.system(size: 11, design: .monospaced))
                .foregroundColor(NPColors.cyan)
                .lineLimit(2)
            Spacer()
            Image(systemName: "xmark")
                .font(.system(size: 11, weight: .bold))
                .foregroundColor(NPColors.cyan)
                .onTapGesture { viewModel.statusBannerMessage = nil }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 7)
        .background(NPColors.cyan.opacity(0.16))
        .clipShape(RoundedRectangle(cornerRadius: 10))
        .overlay(RoundedRectangle(cornerRadius: 10).stroke(NPColors.cyan.opacity(0.45), lineWidth: 1))
    }

    private var tabBar: some View {
        HStack(spacing: 4) {
            ForEach(DeckTab.allCases) { tab in
                let sel = tab == viewModel.activeTab
                let icon: String = {
                    switch tab {
                    case .overview: return "point.topleft.down.curvedto.point.bottomright.up"
                    case .dnsMatrix: return "server.rack"
                    case .services: return "square.grid.2x2"
                    case .diagnostics: return "waveform.path.ecg"
                    }
                }()
                HStack(spacing: 4) {
                    Image(systemName: icon).font(.system(size: 11))
                    Text(tab.rawValue).font(.system(size: 11, weight: sel ? .bold : .medium)).lineLimit(1)
                }
                .foregroundColor(sel ? NPColors.cyan : NPColors.textSecondary)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 7)
                .background(sel ? NPColors.cyan.opacity(0.20) : .clear)
                .clipShape(RoundedRectangle(cornerRadius: 9))
                .overlay(RoundedRectangle(cornerRadius: 9).stroke(sel ? NPColors.cyan.opacity(0.65) : .clear, lineWidth: 1))
                .onTapGesture {
                    viewModel.activeTab = tab
                    if sheetLevel == 0 { sheetLevel = 1 }
                }
            }
        }
        .padding(3)
        .background(NPColors.bgDeep)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(NPColors.glassBorder, lineWidth: 1))
    }

    private var overviewTab: some View {
        let env = viewModel.environment
        let activeSrv = viewModel.dnsServers.first {
            (viewModel.activeProfile.isProfileGenerated && $0.id == viewModel.activeProfile.selectedServerId) ||
            (!viewModel.activeProfile.isProfileGenerated && $0.primaryIp == env.activeDnsIp)
        }
        let activeMetric = activeSrv.flatMap { viewModel.dnsMetrics[$0.id] }
        let activeMs = activeMetric?.latestLatencyMs ?? activeMetric?.avgLatencyMs

        return ScrollView(showsIndicators: false) {
            VStack(spacing: 10) {
                OneClickOptimizeCard(
                    isOptimizing: viewModel.isOptimizing,
                    isProfileActive: viewModel.activeProfile.isProfileGenerated,
                    activeLabel: "\(viewModel.activeProfile.selectedServerName) (\(viewModel.activeProfile.selectedUpstreamIp))",
                    onOptimize: { viewModel.runOneClickOptimize() },
                    onReset: { viewModel.clearActiveProfileMarker() }
                )

                if let opt = viewModel.lastOptimization {
                    GlassPanel(borderColor: NPColors.emerald.opacity(0.6)) {
                        HStack {
                            Text("智能优选报告").font(.system(size: 11.5, weight: .semibold, design: .monospaced)).foregroundColor(NPColors.emerald)
                            Spacer()
                            StatusPillBadge(text: "评分 \(opt.recommendedScore)", accent: NPColors.emerald)
                        }
                        Text("\(opt.recommendedServer.name) (\(opt.recommendedServer.city) · \(opt.recommendedServer.primaryIp))")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundColor(NPColors.textPrimary)
                            .padding(.top, 3)
                        Text(opt.summary).font(.system(size: 11.5)).foregroundColor(NPColors.textSecondary)
                    }
                }

                // Active Hop Card
                GlassPanel {
                    HStack {
                        Text("实时网络跃点路径").font(.system(size: 14, weight: .semibold)).foregroundColor(NPColors.textPrimary)
                        Spacer()
                        StatusPillBadge(text: activeMs.map { "\($0) ms" } ?? "探测中", accent: NPColors.quality(activeMetric?.quality ?? .excellent))
                    }
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("当前位置").font(.system(size: 10)).foregroundColor(NPColors.textMuted)
                            Text(env.city).font(.system(size: 15, weight: .bold)).foregroundColor(NPColors.cyan)
                            Text(env.publicIp).font(.system(size: 10, design: .monospaced)).foregroundColor(NPColors.textSecondary).lineLimit(1)
                        }
                        Spacer()
                        VStack(spacing: 2) {
                            Text("━━ \(activeMs.map { "\($0)ms" } ?? "...") ━━▶")
                                .font(.system(size: 11, weight: .bold, design: .monospaced))
                                .foregroundColor(NPColors.emerald)
                            Text(viewModel.activeProfile.isProfileGenerated ? "加密描述文件" : "系统解析")
                                .font(.system(size: 9.5))
                                .foregroundColor(NPColors.textMuted)
                        }
                        Spacer()
                        VStack(alignment: .trailing, spacing: 2) {
                            Text("DNS 落地点").font(.system(size: 10)).foregroundColor(NPColors.textMuted)
                            Text(env.activeDnsCity).font(.system(size: 15, weight: .bold)).foregroundColor(NPColors.emerald).lineLimit(1)
                            Text(env.activeDnsName).font(.system(size: 10, design: .monospaced)).foregroundColor(NPColors.textSecondary).lineLimit(1)
                        }
                    }
                    .padding(.top, 8)

                    HStack(spacing: 6) {
                        filterChip("DNS 航线", viewModel.showDnsArcsOnMap, NPColors.cyan) { viewModel.showDnsArcsOnMap.toggle() }
                        filterChip("应用航线", viewModel.showServiceArcsOnMap, NPColors.violet) { viewModel.showServiceArcsOnMap.toggle() }
                        filterChip(viewModel.mapCameraMode == .routeFocus ? "路径聚焦" : "全国视角", true, NPColors.emerald) { viewModel.toggleCameraMode() }
                        filterChip(viewModel.isMonitoringActive ? "探测中" : "已暂停", viewModel.isMonitoringActive, viewModel.isMonitoringActive ? NPColors.cyan : NPColors.amber) { viewModel.toggleMonitoring() }
                    }
                    .padding(.top, 10)
                }

                // B站 / 小红书 / 抖音 quick tiles
                GlassPanel {
                    Text("热门应用实时质量速览（点击定位路径）")
                        .font(.system(size: 13.5, weight: .semibold))
                        .foregroundColor(NPColors.textPrimary)
                    HStack(spacing: 8) {
                        ForEach(viewModel.serviceTargets.prefix(3)) { svc in
                            let m = viewModel.serviceMetrics[svc.id]
                            let qCol = NPColors.quality(m?.quality ?? .offline)
                            let brand = Color(hex: svc.accentHex)
                            VStack(alignment: .leading, spacing: 4) {
                                HStack {
                                    Text(svc.shortName).font(.system(size: 12.5, weight: .bold)).foregroundColor(brand)
                                    Spacer()
                                    Circle().fill(qCol).frame(width: 7, height: 7)
                                }
                                Text(m?.totalLatencyMs.map { "\($0) ms" } ?? "探测中")
                                    .font(.system(size: 14.5, weight: .bold, design: .monospaced))
                                    .foregroundColor(NPColors.textPrimary)
                                Text((m?.edgeCity.isEmpty == false ? m!.edgeCity : svc.defaultCity))
                                    .font(.system(size: 10))
                                    .foregroundColor(NPColors.textSecondary)
                            }
                            .padding(9)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(NPColors.bgDeep)
                            .clipShape(RoundedRectangle(cornerRadius: 11))
                            .overlay(RoundedRectangle(cornerRadius: 11).stroke(brand.opacity(0.45), lineWidth: 1))
                            .onTapGesture { viewModel.highlightArc("svc_\(svc.id)") }
                        }
                    }
                    .padding(.top, 8)
                }

                // Jump to Deep Diagnostics
                GlassPanel(borderColor: NPColors.violet.opacity(0.65)) {
                    HStack(spacing: 10) {
                        Image(systemName: "waveform.path.ecg").font(.system(size: 20)).foregroundColor(NPColors.violet)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Wi-Fi & 家庭网络全链路深度诊断").font(.system(size: 13.5, weight: .semibold)).foregroundColor(NPColors.textPrimary)
                            Text("识别本机 TUN / 软路由透明代理 / 双重代理套娃 · 缓冲膨胀评测与前后对比表")
                                .font(.system(size: 11)).foregroundColor(NPColors.textSecondary)
                        }
                        Spacer()
                        StatusPillBadge(text: "进入诊断", accent: NPColors.violet)
                    }
                }
                .onTapGesture {
                    viewModel.activeTab = .diagnostics
                    sheetLevel = 2
                }
            }
            .padding(.bottom, 24)
        }
    }

    private func filterChip(_ title: String, _ active: Bool, _ accent: Color, action: @escaping () -> Void) -> some View {
        Text(title)
            .font(.system(size: 10.5, weight: active ? .bold : .regular))
            .foregroundColor(active ? accent : NPColors.textMuted)
            .lineLimit(1)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 6)
            .background(active ? accent.opacity(0.16) : NPColors.bgDeep)
            .clipShape(RoundedRectangle(cornerRadius: 8))
            .overlay(RoundedRectangle(cornerRadius: 8).stroke(active ? accent.opacity(0.6) : NPColors.glassBorder, lineWidth: 1))
            .onTapGesture(perform: action)
    }

    private var dnsMatrixTab: some View {
        let sorted = viewModel.dnsServers.sorted { a, b in
            let sa = viewModel.dnsMetrics[a.id]?.score ?? -1
            let sb = viewModel.dnsMetrics[b.id]?.score ?? -1
            if sa != sb { return sa > sb }
            return (viewModel.dnsMetrics[a.id]?.avgLatencyMs ?? 9999) < (viewModel.dnsMetrics[b.id]?.avgLatencyMs ?? 9999)
        }
        return ScrollView(showsIndicators: false) {
            VStack(spacing: 10) {
                HStack {
                    Text("持续探测 \(viewModel.dnsServers.count) 个常用 DNS 节点")
                        .font(.system(size: 11.5)).foregroundColor(NPColors.textSecondary)
                    Spacer()
                    Button {
                        showAddDnsSheet = true
                    } label: {
                        HStack(spacing: 3) {
                            Image(systemName: "plus")
                            Text("添加自定义 DNS")
                        }
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundColor(NPColors.cyan)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(NPColors.cyan.opacity(0.16))
                        .clipShape(RoundedRectangle(cornerRadius: 9))
                        .overlay(RoundedRectangle(cornerRadius: 9).stroke(NPColors.cyan.opacity(0.5), lineWidth: 1))
                    }
                }

                ForEach(sorted) { srv in
                    let m = viewModel.dnsMetrics[srv.id]
                    let isActive = (viewModel.activeProfile.isProfileGenerated && viewModel.activeProfile.selectedServerId == srv.id) ||
                        (!viewModel.activeProfile.isProfileGenerated && srv.primaryIp == viewModel.environment.activeDnsIp)
                    let isHi = viewModel.highlightedArcId == "dns_\(srv.id)"
                    let qCol = NPColors.quality(m?.quality ?? .offline)

                    GlassPanel(borderColor: isActive ? NPColors.emerald : (isHi ? NPColors.cyan : NPColors.glassBorder)) {
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                HStack(spacing: 6) {
                                    Text(srv.name).font(.system(size: 14, weight: .semibold)).foregroundColor(NPColors.textPrimary)
                                    if isActive { StatusPillBadge(text: "生效中", accent: NPColors.emerald) }
                                    StatusPillBadge(text: srv.city, accent: NPColors.cyan)
                                }
                                Text("\(srv.primaryIp)\(srv.secondaryIp.isEmpty ? "" : " / \(srv.secondaryIp)") · \(m?.protocolUsed ?? "UDP")")
                                    .font(.system(size: 10.5, design: .monospaced))
                                    .foregroundColor(NPColors.textSecondary)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(m?.latestLatencyMs.map { "\($0) ms" } ?? "--")
                                    .font(.system(size: 15.5, weight: .bold, design: .monospaced))
                                    .foregroundColor(qCol)
                                Text("评分 \(m.map { String($0.score) } ?? "--")")
                                    .font(.system(size: 10, design: .monospaced))
                                    .foregroundColor(NPColors.textSecondary)
                            }
                        }

                        HStack(spacing: 10) {
                            NeonSparklineChart(historyMs: m?.historyMs ?? [], accent: qCol)
                                .frame(height: 26)
                            VStack(alignment: .trailing, spacing: 2) {
                                Text("均值 \(m?.avgLatencyMs.map(String.init) ?? "--")ms · 抖动 \(m?.jitterMs ?? 0)ms")
                                    .font(.system(size: 10, design: .monospaced)).foregroundColor(NPColors.textSecondary)
                                Text(String(format: "丢包 %.0f%%", m?.packetLossPercent ?? 0))
                                    .font(.system(size: 10, design: .monospaced))
                                    .foregroundColor((m?.packetLossPercent ?? 0) > 5 ? NPColors.coral : NPColors.textMuted)
                            }
                        }
                        .padding(.top, 8)

                        HStack {
                            if srv.isCustom {
                                Button { viewModel.removeCustomDns(srv.id) } label: {
                                    Image(systemName: "trash").foregroundColor(NPColors.coral).font(.system(size: 13))
                                }
                            }
                            Spacer()
                            Button("地图路径") { viewModel.highlightArc("dns_\(srv.id)") }
                                .font(.system(size: 11))
                                .foregroundColor(isHi ? NPColors.cyan : NPColors.textSecondary)
                                .padding(.horizontal, 9).padding(.vertical, 5)
                                .background(NPColors.bgDeep)
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(isHi ? NPColors.cyan : NPColors.glassBorder, lineWidth: 1))

                            Button(isActive ? "重新安装" : "一键切换") { viewModel.prepareDnsSwitch(srv) }
                                .font(.system(size: 11, weight: .bold))
                                .foregroundColor(isActive ? NPColors.emerald : NPColors.cyan)
                                .padding(.horizontal, 11).padding(.vertical, 5)
                                .background((isActive ? NPColors.emerald : NPColors.cyan).opacity(0.18))
                                .clipShape(RoundedRectangle(cornerRadius: 8))
                                .overlay(RoundedRectangle(cornerRadius: 8).stroke(isActive ? NPColors.emerald : NPColors.cyan, lineWidth: 1))
                        }
                        .padding(.top, 8)
                    }
                    .onTapGesture { viewModel.highlightArc("dns_\(srv.id)") }
                }
            }
            .padding(.bottom, 24)
        }
    }

    private var servicesTab: some View {
        ScrollView(showsIndicators: false) {
            VStack(spacing: 10) {
                Text("实时探测 B站 / 小红书 / 抖音 等主流服务（点击卡片高亮地图路径）")
                    .font(.system(size: 11.5)).foregroundColor(NPColors.textSecondary)
                    .frame(maxWidth: .infinity, alignment: .leading)

                ForEach(viewModel.serviceTargets) { svc in
                    let m = viewModel.serviceMetrics[svc.id]
                    let qCol = NPColors.quality(m?.quality ?? .offline)
                    let brand = Color(hex: svc.accentHex)
                    let isHi = viewModel.highlightedArcId == "svc_\(svc.id)"

                    GlassPanel(borderColor: isHi ? brand : NPColors.glassBorder) {
                        HStack {
                            Circle().fill(brand).frame(width: 9, height: 9)
                            VStack(alignment: .leading, spacing: 2) {
                                HStack(spacing: 6) {
                                    Text(svc.name).font(.system(size: 14, weight: .semibold)).foregroundColor(NPColors.textPrimary)
                                    StatusPillBadge(text: svc.category, accent: brand)
                                }
                                Text("\(svc.host) · 节点 \(m?.edgeCity.isEmpty == false ? m!.edgeCity : svc.defaultCity)\(m?.resolvedIp.isEmpty == false ? " (\(m!.resolvedIp))" : "")")
                                    .font(.system(size: 10.5, design: .monospaced))
                                    .foregroundColor(NPColors.textSecondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 2) {
                                Text(m?.totalLatencyMs.map { "\($0) ms" } ?? "--")
                                    .font(.system(size: 15, weight: .bold, design: .monospaced))
                                    .foregroundColor(qCol)
                                Text(m?.quality.rawValue ?? "探测中")
                                    .font(.system(size: 10))
                                    .foregroundColor(qCol)
                            }
                        }

                        HStack(spacing: 10) {
                            NeonSparklineChart(historyMs: m?.historyMs ?? [], accent: qCol).frame(height: 24)
                            HStack(spacing: 8) {
                                miniStage("DNS", m?.dnsResolveMs)
                                miniStage("TCP", m?.tcpConnectMs)
                                miniStage("HTTP", m?.httpTtfbMs)
                            }
                        }
                        .padding(.top, 8)
                    }
                    .onTapGesture { viewModel.highlightArc("svc_\(svc.id)") }
                }
            }
            .padding(.bottom, 24)
        }
    }

    private func miniStage(_ label: String, _ ms: Int?) -> some View {
        VStack(spacing: 1) {
            Text(label).font(.system(size: 9)).foregroundColor(NPColors.textMuted)
            Text(ms.map { "\($0)ms" } ?? "--")
                .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
                .foregroundColor(NPColors.textPrimary)
        }
    }
}

private struct DnsProfileInstallSheet: View {
    let server: DnsServerConfig
    let onInstallSafari: () -> Void
    let exportUrl: URL?
    let onCopyIp: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Image(systemName: "checkmark.shield.fill").foregroundColor(NPColors.emerald).font(.title3)
                Text("切换至 \(server.name)").font(.headline).foregroundColor(NPColors.textPrimary)
                Spacer()
                StatusPillBadge(text: server.city, accent: NPColors.cyan)
            }

            Text("iOS 自签版无需付费 VPN 权限，通过苹果官方「加密 DNS 描述文件 (.mobileconfig)」一键接管全系统 DNS（无状态栏 VPN 图标、重启不失效）：")
                .font(.system(size: 12.5))
                .foregroundColor(NPColors.textSecondary)

            VStack(alignment: .leading, spacing: 4) {
                Text("• 目标 IP：\(server.primaryIp)\(server.secondaryIp.isEmpty ? "" : " / \(server.secondaryIp)")")
                Text("• 加密协议：\(!server.dohUrl.isEmpty ? "DoH (\(server.dohUrl))" : (!server.dotHost.isEmpty ? "DoT (\(server.dotHost))" : "DoH 兼容加密通道"))")
                Text("• 安装步骤：点击下方按钮 -> Safari 弹窗点「允许」-> 打开 iPhone「设置」顶部「已下载描述文件」点击安装即可生效。")
            }
            .font(.system(size: 11.5))
            .foregroundColor(NPColors.textPrimary)
            .padding(10)
            .background(NPColors.bgDeep)
            .clipShape(RoundedRectangle(cornerRadius: 10))

            Button(action: onInstallSafari) {
                HStack {
                    Image(systemName: "arrow.down.circle.fill")
                    Text("一键生成并在 Safari 安装描述文件").fontWeight(.bold)
                }
                .foregroundColor(NPColors.bgVoid)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .background(NPColors.emerald)
                .clipShape(RoundedRectangle(cornerRadius: 12))
            }

            HStack(spacing: 10) {
                if let url = exportUrl {
                    ShareLink(item: url) {
                        HStack {
                            Image(systemName: "square.and.arrow.up")
                            Text("导出/隔空投送文件")
                        }
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundColor(NPColors.cyan)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 10)
                        .background(NPColors.cyan.opacity(0.15))
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                    }
                }
                Button(action: onCopyIp) {
                    HStack {
                        Image(systemName: "doc.on.doc")
                        Text("复制 IP")
                    }
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundColor(NPColors.textPrimary)
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .background(NPColors.glassCard)
                    .clipShape(RoundedRectangle(cornerRadius: 10))
                }
            }
            Spacer()
        }
        .padding(18)
        .background(NPColors.bgVoid)
        .preferredColorScheme(.dark)
    }
}

private struct AddCustomDnsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var name = ""
    @State private var ip = ""
    @State private var doh = ""
    @State private var city = "上海"
    let onAdd: (String, String, String, String) -> Void

    var body: some View {
        NavigationStack {
            Form {
                Section("节点信息") {
                    TextField("名称（如：自建 AdGuard）", text: $name)
                    TextField("IPv4 地址（必填，如 223.5.5.5）", text: $ip).keyboardType(.numbersAndPunctuation)
                    TextField("所在城市（用于地图标点，如 杭州）", text: $city)
                    TextField("DoH URL（选填）", text: $doh).keyboardType(.URL)
                }
            }
            .navigationTitle("添加自定义 DNS")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("取消") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("添加") {
                        onAdd(name, ip, doh, city)
                        dismiss()
                    }
                    .disabled(ip.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
        }
        .preferredColorScheme(.dark)
    }
}

private struct ProbeSettingsSheet: View {
    @Environment(\.dismiss) private var dismiss
    @ObservedObject var viewModel: NetPulseViewModel

    var body: some View {
        NavigationStack {
            Form {
                Section("持续探测间隔") {
                    Picker("间隔", selection: $viewModel.probeIntervalSeconds) {
                        Text("3 秒").tag(3)
                        Text("5 秒").tag(5)
                        Text("10 秒").tag(10)
                        Text("30 秒").tag(30)
                    }
                    .pickerStyle(.segmented)
                }
                Section("DNS 探测协议") {
                    Picker("协议", selection: $viewModel.probeProtocol) {
                        ForEach(DnsProbeProtocol.allCases) { p in
                            Text(p.displayName).tag(p)
                        }
                    }
                    .pickerStyle(.inline)
                }
                Section("运行控制") {
                    Toggle("后台持续探测", isOn: Binding(
                        get: { viewModel.isMonitoringActive },
                        set: { _ in viewModel.toggleMonitoring() }
                    ))
                }
            }
            .navigationTitle("探测引擎设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("完成") { dismiss() } }
            }
        }
        .preferredColorScheme(.dark)
    }
}

import SwiftUI

private let chinaCosLat: Double = 0.819152
private let mapMinLon: Double = 72.5
private let mapMaxLon: Double = 136.0
private let mapMinLat: Double = 17.0
private let mapMaxLat: Double = 54.5

struct ChinaNetworkMapView: View {
    let mapData: ChinaMapData?
    let environment: NetworkEnvironment
    let arcs: [MapRouteArc]
    let cameraMode: MapCameraMode
    let bottomInsetFraction: Double

    @State private var userZoom: CGFloat = 1.0
    @State private var gestureZoom: CGFloat = 1.0
    @State private var userPan: CGSize = .zero
    @State private var gesturePan: CGSize = .zero

    private var cameraTarget: (lon: Double, lat: Double, zoom: Double) {
        let focusArc = arcs.first(where: { $0.isHighlighted && !$0.isPrimary }) ?? arcs.first(where: { $0.isPrimary })
        guard cameraMode == .routeFocus, let arc = focusArc else {
            return (105.0, 35.5, 1.0)
        }
        let midLon = (arc.fromPoint.lon + arc.toPoint.lon) * 0.5
        let midLat = (arc.fromPoint.lat + arc.toPoint.lat) * 0.5
        let dist = hypot((arc.toPoint.lon - arc.fromPoint.lon) * chinaCosLat, arc.toPoint.lat - arc.fromPoint.lat)
        let z: Double
        if dist < 2.2 { z = 2.9 }
        else if dist < 6.0 { z = 2.2 }
        else if dist < 13.0 { z = 1.6 }
        else { z = 1.2 }
        return (midLon, midLat, z)
    }

    var body: some View {
        let cam = cameraTarget
        let activeProvinces: Set<String> = {
            var set: Set<String> = [environment.provinceId]
            for a in arcs where a.isPrimary || a.isHighlighted {
                set.insert(a.toProvinceId)
            }
            return set
        }()

        TimelineView(.animation) { timeline in
            let t = timeline.date.timeIntervalSinceReferenceDate
            let packetPhase = (t / 2.2).truncatingRemainder(dividingBy: 1.0)
            let sonarPhase = (t / 2.6).truncatingRemainder(dividingBy: 1.0)
            let radarAngle = (t / 9.0 * 360.0).truncatingRemainder(dividingBy: 360.0)

            Canvas { context, size in
                let visibleH = size.height * (1.0 - bottomInsetFraction * 0.55)
                let totalPanX = userPan.width + gesturePan.width
                let totalPanY = userPan.height + gesturePan.height
                let centerX = size.width * 0.5 + totalPanX
                let centerY = visibleH * 0.52 + totalPanY

                let xSpanDeg = (mapMaxLon - mapMinLon) * chinaCosLat
                let ySpanDeg = (mapMaxLat - mapMinLat)
                let baseScale = min((size.width * 0.92) / xSpanDeg, (visibleH * 0.84) / ySpanDeg)
                let effZoom = min(6.5, max(0.75, cam.zoom * Double(userZoom * gestureZoom)))
                let scale = baseScale * effZoom

                func project(_ lon: Double, _ lat: Double) -> CGPoint {
                    let dx = (lon - cam.lon) * chinaCosLat * scale
                    let dy = (cam.lat - lat) * scale
                    return CGPoint(x: centerX + dx, y: centerY + dy)
                }

                func projectPt(_ pt: GeoPoint) -> CGPoint { project(pt.lon, pt.lat) }

                let originPos = projectPt(environment.location)

                // 1. Background Void + Radial Cyber Glow
                context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(NPColors.bgVoid))
                let glowRadius = max(size.width, size.height) * 0.55
                context.fill(
                    Path(CGRect(origin: .zero, size: size)),
                    with: .radialGradient(
                        Gradient(colors: [NPColors.cyan.opacity(0.14), Color(hex: 0x0B1E34).opacity(0.06), .clear]),
                        center: originPos,
                        startRadius: 4,
                        endRadius: glowRadius
                    )
                )

                // 2. Tactical Lat/Lon Grid
                let gridStep = scale > 28 ? 2.5 : 5.0
                var lon = 75.0
                while lon <= 135.0 {
                    let p0 = project(lon, 17.0)
                    let p1 = project(lon, 54.5)
                    if p0.x >= -20 && p0.x <= size.width + 20 {
                        var path = Path()
                        path.move(to: p0)
                        path.addLine(to: p1)
                        context.stroke(path, with: .color(NPColors.mapGrid), lineWidth: 0.8)
                    }
                    lon += gridStep
                }
                var lat = 20.0
                while lat <= 52.5 {
                    let p0 = project(72.5, lat)
                    let p1 = project(136.0, lat)
                    if p0.y >= -20 && p0.y <= size.height + 20 {
                        var path = Path()
                        path.move(to: p0)
                        path.addLine(to: p1)
                        context.stroke(path, with: .color(NPColors.mapGrid), lineWidth: 0.8)
                    }
                    lat += gridStep
                }

                // Radar sweep around user city
                let radarR = min(170.0, max(64.0, 68.0 * effZoom))
                let rad: Double = radarAngle * Double.pi / 180.0
                let radarEnd = CGPoint(
                    x: originPos.x + CGFloat(Foundation.cos(rad) * radarR),
                    y: originPos.y + CGFloat(Foundation.sin(rad) * radarR)
                )
                context.stroke(
                    Path(ellipseIn: CGRect(x: originPos.x - radarR, y: originPos.y - radarR, width: radarR * 2, height: radarR * 2)),
                    with: .color(NPColors.cyan.opacity(0.09)),
                    lineWidth: 1
                )
                var sweepPath = Path()
                sweepPath.move(to: originPos)
                sweepPath.addLine(to: radarEnd)
                context.stroke(
                    sweepPath,
                    with: .linearGradient(
                        Gradient(colors: [NPColors.cyan.opacity(0.35), .clear]),
                        startPoint: originPos,
                        endPoint: radarEnd
                    ),
                    lineWidth: 1.8
                )

                // 3. China 34 Provinces Polygons
                if let map = mapData {
                    for province in map.provinces {
                        let isOriginProv = province.id == environment.provinceId
                        let isTargetProv = activeProvinces.contains(province.id) && !isOriginProv

                        for ring in province.polygons where ring.count >= 3 {
                            var path = Path()
                            path.move(to: projectPt(ring[0]))
                            for i in 1..<ring.count {
                                path.addLine(to: projectPt(ring[i]))
                            }
                            path.closeSubpath()

                            let fillColor: Color = isOriginProv
                                ? NPColors.cyan.opacity(0.28)
                                : (isTargetProv ? NPColors.emerald.opacity(0.24) : NPColors.mapLandFill)
                            context.fill(path, with: .color(fillColor))

                            if isOriginProv || isTargetProv {
                                let glow = isOriginProv ? NPColors.cyan : NPColors.emerald
                                context.stroke(path, with: .color(glow.opacity(0.28)), lineWidth: 5)
                                context.stroke(path, with: .color(glow), lineWidth: 1.5)
                            } else {
                                context.stroke(path, with: .color(NPColors.mapBorder.opacity(0.75)), lineWidth: 0.9)
                            }
                        }
                    }

                    // Nine-dash line segments
                    for (p0, p1) in map.nineDashLine {
                        var dashPath = Path()
                        dashPath.move(to: projectPt(p0))
                        dashPath.addLine(to: projectPt(p1))
                        context.stroke(
                            dashPath,
                            with: .color(NPColors.mapBorder.opacity(0.65)),
                            style: StrokeStyle(lineWidth: 1.5, lineCap: .round, dash: [6, 5])
                        )
                    }
                }

                // 4. Adaptive City Dots & Labels
                var activeCityNames: Set<String> = [environment.city]
                for a in arcs where a.isPrimary || a.isHighlighted {
                    activeCityNames.insert(String(a.toCity.split(separator: " ").first ?? ""))
                }
                let maxTier = effZoom >= 2.3 ? 3 : (effZoom >= 1.45 ? 2 : 1)

                for city in ChinaCityCatalog.cities {
                    let isActive = activeCityNames.contains(city.name)
                    if city.tier > maxTier && !isActive { continue }
                    let pos = projectPt(city.location)
                    if pos.x < -30 || pos.x > size.width + 30 || pos.y < -30 || pos.y > size.height + 30 { continue }

                    let r: CGFloat = isActive ? 3.5 : (city.tier == 1 ? 2.4 : 1.7)
                    let dotColor = isActive ? NPColors.cyan : Color(hex: 0x5D92C4)
                    context.fill(Path(ellipseIn: CGRect(x: pos.x - r * 2, y: pos.y - r * 2, width: r * 4, height: r * 4)), with: .color(dotColor.opacity(0.3)))
                    context.fill(Path(ellipseIn: CGRect(x: pos.x - r, y: pos.y - r, width: r * 2, height: r * 2)), with: .color(dotColor))

                    let labelText = Text(city.name)
                        .font(.system(size: isActive ? 11.5 : (city.tier == 1 ? 9.5 : 8.5), weight: isActive ? .bold : .regular))
                        .foregroundColor(isActive ? NPColors.textPrimary : NPColors.textSecondary.opacity(0.85))
                    context.draw(labelText, at: CGPoint(x: pos.x + r + 4, y: pos.y), anchor: .leading)
                }

                // 5. Secondary Arcs (Probed DNS & Popular Services)
                for arc in arcs where !arc.isPrimary {
                    let from = projectPt(arc.fromPoint)
                    let to = projectPt(arc.toPoint)
                    let col = arc.routeKind == .service ? NPColors.violet : NPColors.quality(arc.quality)
                    drawArc(
                        context: &context,
                        canvasSize: size,
                        from: from,
                        to: to,
                        color: col,
                        isPrimary: false,
                        isHighlighted: arc.isHighlighted,
                        packetPhase: packetPhase,
                        pillText: arc.isHighlighted ? arcPillText(arc) : nil
                    )
                }

                // 6. Primary Active DNS Arc on Top (e.g., 上海 -> 杭州 阿里公共 DNS)
                if let primary = arcs.first(where: { $0.isPrimary }) {
                    let from = projectPt(primary.fromPoint)
                    let to = projectPt(primary.toPoint)
                    let col = NPColors.quality(primary.quality)
                    drawArc(
                        context: &context,
                        canvasSize: size,
                        from: from,
                        to: to,
                        color: col,
                        isPrimary: true,
                        isHighlighted: true,
                        packetPhase: packetPhase,
                        pillText: arcPillText(primary)
                    )

                    let tp = (sonarPhase + 0.45).truncatingRemainder(dividingBy: 1.0)
                    let tr = 6.0 + 16.0 * tp
                    context.stroke(
                        Path(ellipseIn: CGRect(x: to.x - tr, y: to.y - tr, width: tr * 2, height: tr * 2)),
                        with: .color(col.opacity((1.0 - tp) * 0.65)),
                        lineWidth: 1.8
                    )
                    context.fill(Path(ellipseIn: CGRect(x: to.x - 5, y: to.y - 5, width: 10, height: 10)), with: .color(col))
                    context.fill(Path(ellipseIn: CGRect(x: to.x - 2.2, y: to.y - 2.2, width: 4.4, height: 4.4)), with: .color(.white))
                }

                // 7. User Origin Sonar Beacon & Crosshair
                let s1R = 8.0 + 28.0 * sonarPhase
                let s2Phase = (sonarPhase + 0.5).truncatingRemainder(dividingBy: 1.0)
                let s2R = 8.0 + 28.0 * s2Phase

                context.stroke(
                    Path(ellipseIn: CGRect(x: originPos.x - s1R, y: originPos.y - s1R, width: s1R * 2, height: s1R * 2)),
                    with: .color(NPColors.cyan.opacity((1.0 - sonarPhase) * 0.72)),
                    lineWidth: 2.0
                )
                context.stroke(
                    Path(ellipseIn: CGRect(x: originPos.x - s2R, y: originPos.y - s2R, width: s2R * 2, height: s2R * 2)),
                    with: .color(NPColors.cyan.opacity((1.0 - s2Phase) * 0.52)),
                    lineWidth: 1.3
                )

                var cross = Path()
                cross.move(to: CGPoint(x: originPos.x - 14, y: originPos.y))
                cross.addLine(to: CGPoint(x: originPos.x - 8, y: originPos.y))
                cross.move(to: CGPoint(x: originPos.x + 8, y: originPos.y))
                cross.addLine(to: CGPoint(x: originPos.x + 14, y: originPos.y))
                cross.move(to: CGPoint(x: originPos.x, y: originPos.y - 14))
                cross.addLine(to: CGPoint(x: originPos.x, y: originPos.y - 8))
                cross.move(to: CGPoint(x: originPos.x, y: originPos.y + 8))
                cross.addLine(to: CGPoint(x: originPos.x, y: originPos.y + 14))
                context.stroke(cross, with: .color(NPColors.cyan.opacity(0.8)), lineWidth: 1.4)

                context.fill(Path(ellipseIn: CGRect(x: originPos.x - 9, y: originPos.y - 9, width: 18, height: 18)), with: .color(NPColors.cyan.opacity(0.3)))
                context.fill(Path(ellipseIn: CGRect(x: originPos.x - 5, y: originPos.y - 5, width: 10, height: 10)), with: .color(NPColors.cyan))
                context.fill(Path(ellipseIn: CGRect(x: originPos.x - 2.2, y: originPos.y - 2.2, width: 4.4, height: 4.4)), with: .color(.white))
            }
        }
        .gesture(
            MagnificationGesture()
                .onChanged { val in gestureZoom = val }
                .onEnded { val in
                    userZoom = min(4.5, max(0.6, userZoom * val))
                    gestureZoom = 1.0
                }
        )
        .simultaneousGesture(
            DragGesture()
                .onChanged { val in gesturePan = val.translation }
                .onEnded { val in
                    userPan = CGSize(
                        width: min(320, max(-320, userPan.width + val.translation.width)),
                        height: min(320, max(-320, userPan.height + val.translation.height))
                    )
                    gesturePan = .zero
                }
        )
        .onTapGesture(count: 2) {
            withAnimation(.spring()) {
                userZoom = 1.0
                userPan = .zero
            }
        }
    }

    private func arcPillText(_ arc: MapRouteArc) -> String {
        let ms = arc.latencyMs.map { "\($0)ms" } ?? "探测中"
        let city = String(arc.toCity.split(separator: " ").first ?? Substring(arc.toCity))
        return "\(ms) · \(city)"
    }

    private func drawArc(
        context: inout GraphicsContext,
        canvasSize: CGSize,
        from: CGPoint,
        to: CGPoint,
        color: Color,
        isPrimary: Bool,
        isHighlighted: Bool,
        packetPhase: Double,
        pillText: String?
    ) {
        let dist = hypot(to.x - from.x, to.y - from.y)

        if dist < 12 {
            guard isPrimary || isHighlighted else { return }
            let r: CGFloat = 20
            let center = CGPoint(x: from.x + r, y: from.y - r * 0.7)
            let rect = CGRect(x: center.x - r, y: center.y - r, width: r * 2, height: r * 2)
            context.stroke(Path(ellipseIn: rect), with: .color(color.opacity(0.28)), lineWidth: 5)
            context.stroke(Path(ellipseIn: rect), with: .color(color), lineWidth: 1.8)
            let ang: Double = packetPhase * 2.0 * Double.pi
            let orb = CGPoint(
                x: center.x + CGFloat(Foundation.cos(ang)) * r,
                y: center.y + CGFloat(Foundation.sin(ang)) * r
            )
            context.fill(Path(ellipseIn: CGRect(x: orb.x - 3, y: orb.y - 3, width: 6, height: 6)), with: .color(.white))
            if let text = pillText {
                drawPill(context: &context, canvasSize: canvasSize, center: CGPoint(x: center.x, y: center.y - r - 14), text: text, accent: color)
            }
            return
        }

        let midX = (from.x + to.x) * 0.5
        let midY = (from.y + to.y) * 0.5
        var nx = -(to.y - from.y) / dist
        var ny = (to.x - from.x) / dist
        if ny > 0 { nx = -nx; ny = -ny }
        let lift = min(130.0, max(24.0, dist * 0.28))
        let ctrl = CGPoint(x: midX + nx * lift, y: midY + ny * lift)

        var arcPath = Path()
        arcPath.move(to: from)
        arcPath.addQuadCurve(to: to, control: ctrl)

        if isPrimary || isHighlighted {
            context.stroke(arcPath, with: .color(color.opacity(isPrimary ? 0.24 : 0.16)), style: StrokeStyle(lineWidth: isPrimary ? 9 : 6, lineCap: .round))
            context.stroke(
                arcPath,
                with: .linearGradient(Gradient(colors: [NPColors.cyan, color]), startPoint: from, endPoint: to),
                style: StrokeStyle(lineWidth: isPrimary ? 2.4 : 1.8, lineCap: .round)
            )

            let cometCount = isPrimary ? 3 : 2
            for k in 0..<cometCount {
                let headT = (packetPhase + Double(k) / Double(cometCount)).truncatingRemainder(dividingBy: 1.0)
                for seg in 0..<7 {
                    let t = headT - Double(seg) * 0.018
                    if t < 0 || t > 1 { continue }
                    let pt = quadPoint(from, ctrl, to, t)
                    let alpha = (1.0 - Double(seg) / 7.0) * (isPrimary ? 0.95 : 0.78)
                    let rad = (isPrimary ? 4.0 : 3.2) * (1.0 - Double(seg) * 0.1)
                    context.fill(Path(ellipseIn: CGRect(x: pt.x - rad * 1.6, y: pt.y - rad * 1.6, width: rad * 3.2, height: rad * 3.2)), with: .color(color.opacity(alpha * 0.5)))
                    context.fill(Path(ellipseIn: CGRect(x: pt.x - rad * 0.7, y: pt.y - rad * 0.7, width: rad * 1.4, height: rad * 1.4)), with: .color(.white.opacity(alpha)))
                }
            }

            if let text = pillText {
                let apex = quadPoint(from, ctrl, to, 0.5)
                drawPill(context: &context, canvasSize: canvasSize, center: CGPoint(x: apex.x, y: apex.y - 18), text: text, accent: color)
            }
        } else {
            context.stroke(
                arcPath,
                with: .color(color.opacity(0.20)),
                style: StrokeStyle(lineWidth: 1.0, dash: [6, 6], dashPhase: -packetPhase * 24)
            )
            context.fill(Path(ellipseIn: CGRect(x: to.x - 2.5, y: to.y - 2.5, width: 5, height: 5)), with: .color(color.opacity(0.55)))
        }
    }

    private func drawPill(context: inout GraphicsContext, canvasSize: CGSize, center: CGPoint, text: String, accent: Color) {
        let resolved = context.resolve(
            Text(text)
                .font(.system(size: 10.5, weight: .bold, design: .monospaced))
                .foregroundColor(accent)
        )
        let textSize = resolved.measure(in: CGSize(width: 240, height: 30))
        let w = textSize.width + 16
        let h = textSize.height + 8
        let x = min(max(10, center.x - w * 0.5), max(10, canvasSize.width - w - 10))
        let y = min(max(12, center.y - h * 0.5), max(12, canvasSize.height - h - 12))
        let rect = CGRect(x: x, y: y, width: w, height: h)
        let rounded = Path(roundedRect: rect, cornerRadius: h * 0.5)
        context.fill(rounded, with: .color(Color(hex: 0x07111F).opacity(0.90)))
        context.stroke(rounded, with: .color(accent.opacity(0.85)), lineWidth: 1.2)
        context.draw(resolved, at: CGPoint(x: rect.midX, y: rect.midY), anchor: .center)
    }

    private func quadPoint(_ p0: CGPoint, _ p1: CGPoint, _ p2: CGPoint, _ t: Double) -> CGPoint {
        let inv = 1.0 - t
        return CGPoint(
            x: inv * inv * p0.x + 2 * inv * t * p1.x + t * t * p2.x,
            y: inv * inv * p0.y + 2 * inv * t * p1.y + t * t * p2.y
        )
    }
}

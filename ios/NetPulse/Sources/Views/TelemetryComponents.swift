import SwiftUI

struct GlassPanel<Content: View>: View {
    var borderColor: Color = NPColors.glassBorder
    var backgroundColor: Color = NPColors.glassCard
    var cornerRadius: CGFloat = 16
    @ViewBuilder var content: () -> Content

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            content()
        }
        .padding(12)
        .background(backgroundColor)
        .clipShape(RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                .stroke(
                    LinearGradient(
                        colors: [borderColor.opacity(0.9), borderColor.opacity(0.25)],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 1
                )
        )
    }
}

struct StatusPillBadge: View {
    let text: String
    let accent: Color

    var body: some View {
        Text(text)
            .font(.system(size: 10.5, weight: .semibold, design: .monospaced))
            .foregroundColor(accent)
            .padding(.horizontal, 8)
            .padding(.vertical, 3)
            .background(accent.opacity(0.14))
            .clipShape(Capsule())
            .overlay(Capsule().stroke(accent.opacity(0.45), lineWidth: 1))
    }
}

struct PulsingDot: View {
    let color: Color
    var size: CGFloat = 9
    @State private var pulse = false

    var body: some View {
        Circle()
            .fill(color.opacity(pulse ? 1.0 : 0.35))
            .frame(width: size, height: size)
            .onAppear {
                withAnimation(.easeInOut(duration: 0.9).repeatForever(autoreverses: true)) {
                    pulse = true
                }
            }
    }
}

struct NeonSparklineChart: View {
    let historyMs: [Int]
    let accent: Color

    var body: some View {
        Canvas { context, size in
            if historyMs.isEmpty {
                var base = Path()
                base.move(to: CGPoint(x: 0, y: size.height * 0.5))
                base.addLine(to: CGPoint(x: size.width, y: size.height * 0.5))
                context.stroke(base, with: .color(NPColors.glassBorder), lineWidth: 1)
                return
            }

            let valid = historyMs.filter { $0 > 0 }
            let maxVal = Double(max(30, valid.max() ?? 100))
            let count = historyMs.count
            let stepX = count > 1 ? size.width / CGFloat(count - 1) : size.width

            var line = Path()
            var fill = Path()
            var started = false
            var lastPt: CGPoint?

            for (i, v) in historyMs.enumerated() {
                let x = count > 1 ? CGFloat(i) * stepX : size.width * 0.5
                if v <= 0 {
                    context.fill(Path(ellipseIn: CGRect(x: x - 2, y: size.height - 4, width: 4, height: 4)), with: .color(NPColors.coral))
                    continue
                }
                let norm = min(0.95, max(0.06, Double(v) / (maxVal * 1.15)))
                let y = size.height * CGFloat(1.0 - norm)
                let pt = CGPoint(x: x, y: y)
                if !started {
                    line.move(to: pt)
                    fill.move(to: CGPoint(x: pt.x, y: size.height))
                    fill.addLine(to: pt)
                    started = true
                } else {
                    line.addLine(to: pt)
                    fill.addLine(to: pt)
                }
                lastPt = pt
            }

            if started, let last = lastPt {
                fill.addLine(to: CGPoint(x: last.x, y: size.height))
                fill.closeSubpath()
                context.fill(
                    fill,
                    with: .linearGradient(
                        Gradient(colors: [accent.opacity(0.28), .clear]),
                        startPoint: CGPoint(x: 0, y: 0),
                        endPoint: CGPoint(x: 0, y: size.height)
                    )
                )
                context.stroke(line, with: .color(accent), style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
                context.fill(Path(ellipseIn: CGRect(x: last.x - 4.5, y: last.y - 4.5, width: 9, height: 9)), with: .color(accent.opacity(0.35)))
                context.fill(Path(ellipseIn: CGRect(x: last.x - 2, y: last.y - 2, width: 4, height: 4)), with: .color(.white))
            }
        }
    }
}

struct OneClickOptimizeCard: View {
    let isOptimizing: Bool
    let isProfileActive: Bool
    let activeLabel: String
    let onOptimize: () -> Void
    let onReset: () -> Void

    var body: some View {
        let accent = isProfileActive ? NPColors.emerald : NPColors.cyan
        HStack(spacing: 12) {
            ZStack {
                Circle()
                    .stroke(accent.opacity(0.28), lineWidth: 2.5)
                    .frame(width: 38, height: 38)
                if isOptimizing {
                    ProgressView().tint(accent)
                } else {
                    Image(systemName: isProfileActive ? "checkmark.shield.fill" : "bolt.fill")
                        .foregroundColor(accent)
                        .font(.system(size: 17, weight: .bold))
                }
            }

            VStack(alignment: .leading, spacing: 2) {
                Text(
                    isOptimizing ? "正在极速优选最佳 DNS 线路..." :
                    (isProfileActive ? "原生加密 DNS 已配置 · 点击重新优选" : "一键智能优化并安装加密 DNS")
                )
                .font(.system(size: 14, weight: .semibold))
                .foregroundColor(NPColors.textPrimary)

                Text(
                    isOptimizing ? "并行实测 B站 / 小红书 / 抖音 解析速度与抖动" :
                    (isProfileActive ? "当前方案：\(activeLabel)（免 VPN 图标、永久生效）" : "通过 iOS 原生描述文件切换系统加密 DNS，自签可用")
                )
                .font(.system(size: 11))
                .foregroundColor(NPColors.textSecondary)
                .lineLimit(2)
            }

            Spacer(minLength: 4)

            if isProfileActive && !isOptimizing {
                Button("重置") { onReset() }
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundColor(NPColors.coral)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 5)
                    .background(NPColors.coral.opacity(0.16))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                    .overlay(RoundedRectangle(cornerRadius: 8).stroke(NPColors.coral.opacity(0.55), lineWidth: 1))
            }
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(
            LinearGradient(
                colors: [accent.opacity(0.22), NPColors.violet.opacity(0.15)],
                startPoint: .leading,
                endPoint: .trailing
            )
        )
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(accent.opacity(0.65), lineWidth: 1.2)
        )
        .onTapGesture {
            if !isOptimizing { onOptimize() }
        }
    }
}

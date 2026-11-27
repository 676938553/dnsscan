import SwiftUI

enum NPColors {
    static let bgVoid = Color(hex: 0x050911)
    static let bgDeep = Color(hex: 0x08101D)
    static let glassSurface = Color(hex: 0x0B1422).opacity(0.86)
    static let glassCard = Color(hex: 0x0F1C2E).opacity(0.82)
    static let glassBorder = Color(hex: 0x1D3856)
    static let glassBorderBright = Color(hex: 0x2B5884)

    static let cyan = Color(hex: 0x00E5FF)
    static let emerald = Color(hex: 0x00FFA3)
    static let amber = Color(hex: 0xFFB800)
    static let coral = Color(hex: 0xFF3B6B)
    static let violet = Color(hex: 0x8B5CF6)

    static let textPrimary = Color(hex: 0xEAF4FF)
    static let textSecondary = Color(hex: 0x8AA5C2)
    static let textMuted = Color(hex: 0x55708E)

    static let mapLandFill = Color(hex: 0x0A1626)
    static let mapBorder = Color(hex: 0x234B72)
    static let mapGrid = Color(hex: 0x0F2034)

    static func quality(_ q: ProbeQuality) -> Color {
        switch q {
        case .excellent: return emerald
        case .good: return cyan
        case .fair: return amber
        case .poor: return coral
        case .offline: return textMuted
        }
    }

    static func grade(_ g: BufferbloatGrade) -> Color {
        switch g {
        case .aPlus, .a: return emerald
        case .b: return cyan
        case .c: return amber
        case .d, .f: return coral
        case .unknown: return textMuted
        }
    }

    static func severity(_ s: SeverityLevel) -> Color {
        switch s {
        case .critical: return coral
        case .moderate: return amber
        case .minor: return cyan
        }
    }
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }
}

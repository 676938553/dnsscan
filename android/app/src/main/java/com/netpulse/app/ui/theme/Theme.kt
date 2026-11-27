package com.netpulse.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.netpulse.app.diagnostics.BufferbloatGrade
import com.netpulse.app.diagnostics.SeverityLevel
import com.netpulse.app.model.ProbeQuality

object NetPulseColors {
    val BgVoid = Color(0xFF050911)
    val BgDeep = Color(0xFF08101D)
    val GlassSurface = Color(0xD60B1422)
    val GlassCard = Color(0xCC0F1C2E)
    val GlassBorder = Color(0xFF1D3856)
    val GlassBorderBright = Color(0xFF2B5884)

    val Cyan = Color(0xFF00E5FF)
    val Emerald = Color(0xFF00FFA3)
    val Amber = Color(0xFFFFB800)
    val Coral = Color(0xFFFF3B6B)
    val Violet = Color(0xFF8B5CF6)

    val TextPrimary = Color(0xFFEAF4FF)
    val TextSecondary = Color(0xFF8AA5C2)
    val TextMuted = Color(0xFF55708E)

    val MapLandFill = Color(0xFF0A1626)
    val MapLandHighlight = Color(0xFF102A44)
    val MapBorder = Color(0xFF234B72)
    val MapBorderActive = Color(0xFF00E5FF)
    val MapGrid = Color(0xFF0F2034)
}

fun qualityColor(quality: ProbeQuality): Color = when (quality) {
    ProbeQuality.EXCELLENT -> NetPulseColors.Emerald
    ProbeQuality.GOOD -> NetPulseColors.Cyan
    ProbeQuality.FAIR -> NetPulseColors.Amber
    ProbeQuality.POOR -> NetPulseColors.Coral
    ProbeQuality.OFFLINE -> NetPulseColors.TextMuted
}

fun gradeColor(grade: BufferbloatGrade): Color = when (grade) {
    BufferbloatGrade.A_PLUS, BufferbloatGrade.A -> NetPulseColors.Emerald
    BufferbloatGrade.B -> NetPulseColors.Cyan
    BufferbloatGrade.C -> NetPulseColors.Amber
    BufferbloatGrade.D, BufferbloatGrade.F -> NetPulseColors.Coral
    BufferbloatGrade.UNKNOWN -> NetPulseColors.TextMuted
}

fun severityColor(severity: SeverityLevel): Color = when (severity) {
    SeverityLevel.CRITICAL -> NetPulseColors.Coral
    SeverityLevel.MODERATE -> NetPulseColors.Amber
    SeverityLevel.MINOR -> NetPulseColors.Cyan
}

private val NetPulseDarkScheme = darkColorScheme(
    primary = NetPulseColors.Cyan,
    onPrimary = NetPulseColors.BgVoid,
    secondary = NetPulseColors.Emerald,
    onSecondary = NetPulseColors.BgVoid,
    tertiary = NetPulseColors.Violet,
    background = NetPulseColors.BgVoid,
    onBackground = NetPulseColors.TextPrimary,
    surface = NetPulseColors.BgDeep,
    onSurface = NetPulseColors.TextPrimary,
    surfaceVariant = NetPulseColors.GlassCard,
    onSurfaceVariant = NetPulseColors.TextSecondary,
    outline = NetPulseColors.GlassBorder,
    error = NetPulseColors.Coral
)

private val NetPulseTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        letterSpacing = 0.5.sp,
        color = NetPulseColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        letterSpacing = 0.3.sp,
        color = NetPulseColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = NetPulseColors.TextPrimary
    ),
    bodySmall = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        color = NetPulseColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        color = NetPulseColors.TextPrimary
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 10.5.sp,
        color = NetPulseColors.TextSecondary
    )
)

@Composable
fun NetPulseTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = NetPulseDarkScheme,
        typography = NetPulseTypography,
        content = content
    )
}

package com.netpulse.app.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.netpulse.app.diagnostics.ChannelCongestionInfo
import com.netpulse.app.ui.theme.NetPulseColors

@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = NetPulseColors.GlassBorder,
    backgroundColor: Color = NetPulseColors.GlassCard,
    cornerRadius: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Column(
        modifier = modifier
            .clip(shape)
            .background(backgroundColor)
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(borderColor.copy(alpha = 0.9f), borderColor.copy(alpha = 0.25f))
                ),
                shape = shape
            )
            .padding(12.dp),
        content = content
    )
}

@Composable
fun StatusPillBadge(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f))
    ) {
        Text(
            text = text,
            color = accent,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

@Composable
fun PulsingStatusDot(
    color: Color,
    size: Dp = 8.dp
) {
    val transition = rememberInfiniteTransition(label = "dotPulse")
    val alpha by transition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dotAlpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}

@Composable
fun NeonSparklineChart(
    historyMs: List<Int>,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        if (historyMs.isEmpty()) {
            drawLine(
                color = NetPulseColors.GlassBorder,
                start = Offset(0f, size.height * 0.5f),
                end = Offset(size.width, size.height * 0.5f),
                strokeWidth = 1.5f
            )
            return@Canvas
        }

        val validValues = historyMs.filter { it > 0 }
        val maxVal = (validValues.maxOrNull() ?: 100).coerceAtLeast(30).toFloat()
        val count = historyMs.size
        val stepX = if (count > 1) size.width / (count - 1) else size.width

        val linePath = Path()
        val fillPath = Path()
        var started = false
        var lastValidOffset: Offset? = null

        for (i in historyMs.indices) {
            val v = historyMs[i]
            val x = if (count > 1) i * stepX else size.width * 0.5f
            if (v <= 0) {
                // Draw tiny crimson drop marker at bottom for timeout packets
                drawCircle(
                    color = NetPulseColors.Coral,
                    radius = 2.6f,
                    center = Offset(x, size.height - 3f)
                )
                continue
            }
            val norm = (v / (maxVal * 1.15f)).coerceIn(0.06f, 0.95f)
            val y = size.height * (1f - norm)
            val pt = Offset(x, y)
            if (!started) {
                linePath.moveTo(pt.x, pt.y)
                fillPath.moveTo(pt.x, size.height)
                fillPath.lineTo(pt.x, pt.y)
                started = true
            } else {
                linePath.lineTo(pt.x, pt.y)
                fillPath.lineTo(pt.x, pt.y)
            }
            lastValidOffset = pt
        }

        if (started && lastValidOffset != null) {
            fillPath.lineTo(lastValidOffset.x, size.height)
            fillPath.close()
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(accentColor.copy(alpha = 0.30f), Color.Transparent)
                )
            )
            drawPath(
                path = linePath,
                color = accentColor,
                style = Stroke(width = 2.4f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            drawCircle(color = accentColor.copy(alpha = 0.4f), radius = 6f, center = lastValidOffset)
            drawCircle(color = Color.White, radius = 2.6f, center = lastValidOffset)
        }
    }
}

@Composable
fun OneClickOptimizeButton(
    isOptimizing: Boolean,
    isTunnelActive: Boolean,
    activeServerLabel: String,
    onOptimizeClick: () -> Unit,
    onDisconnectClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "optSweep")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing)),
        label = "sweep"
    )

    val accent = if (isTunnelActive) NetPulseColors.Emerald else NetPulseColors.Cyan
    val shape = RoundedCornerShape(16.dp)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.horizontalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.22f),
                        NetPulseColors.Violet.copy(alpha = 0.16f)
                    )
                )
            )
            .border(1.2.dp, accent.copy(alpha = 0.65f), shape)
            .clickable(enabled = !isOptimizing) { onOptimizeClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = accent.copy(alpha = 0.18f),
                    style = Stroke(width = 3.dp.toPx())
                )
                if (isOptimizing) {
                    drawArc(
                        color = accent,
                        startAngle = sweepAngle,
                        sweepAngle = 110f,
                        useCenter = false,
                        style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                    )
                } else {
                    drawCircle(
                        color = accent.copy(alpha = 0.75f),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }
            Icon(
                imageVector = if (isTunnelActive && !isOptimizing) Icons.Rounded.CheckCircle else Icons.Rounded.Bolt,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = when {
                    isOptimizing -> "正在极速优选最佳 DNS 线路..."
                    isTunnelActive -> "DNS 加速隧道运行中 · 点击重新优选"
                    else -> "一键智能优化并切换最佳 DNS"
                },
                style = MaterialTheme.typography.titleMedium,
                color = NetPulseColors.TextPrimary
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = when {
                    isOptimizing -> "并行实测 B站 / 小红书 / 抖音 解析速度与抖动"
                    isTunnelActive -> "当前接管：$activeServerLabel（业务流量 100% 直连）"
                    else -> "自动测速并建立本地轻量 DNS 隧道，零额外流量损耗"
                },
                style = MaterialTheme.typography.bodySmall,
                color = NetPulseColors.TextSecondary
            )
        }

        if (isTunnelActive && !isOptimizing) {
            Spacer(Modifier.width(8.dp))
            Surface(
                color = NetPulseColors.Coral.copy(alpha = 0.18f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, NetPulseColors.Coral.copy(alpha = 0.55f)),
                modifier = Modifier.clickable { onDisconnectClick() }
            ) {
                Text(
                    text = "断开",
                    color = NetPulseColors.Coral,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/** Neon RF Channel Congestion Spectrum Bar Chart for 2.4 GHz & 5 GHz bands */
@Composable
fun ChannelSpectrumBarChart(
    title: String,
    channels: List<ChannelCongestionInfo>,
    recommendedChannel: Int,
    modifier: Modifier = Modifier
) {
    val maxAp = (channels.maxOfOrNull { it.apCount } ?: 1).coerceAtLeast(3)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = title, style = MaterialTheme.typography.labelMedium, color = NetPulseColors.TextPrimary)
            StatusPillBadge(text = "推荐 Ch $recommendedChannel", accent = NetPulseColors.Emerald)
        }
        Spacer(Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp)
        ) {
            if (channels.isEmpty()) return@Canvas
            val barSlot = size.width / channels.size
            val barWidth = (barSlot * 0.58f).coerceIn(8f, 28f)
            val usableH = size.height - 14f

            // Baseline
            drawLine(
                color = NetPulseColors.GlassBorder,
                start = Offset(0f, usableH),
                end = Offset(size.width, usableH),
                strokeWidth = 1f
            )

            channels.forEachIndexed { idx, info ->
                val centerX = idx * barSlot + barSlot * 0.5f
                val ratio = (info.apCount.toFloat() / maxAp).coerceIn(0.06f, 1f)
                val barH = if (info.apCount == 0) 4f else usableH * ratio
                val barColor = when {
                    info.channel == recommendedChannel -> NetPulseColors.Emerald
                    info.isCurrent -> NetPulseColors.Cyan
                    info.isDfs -> NetPulseColors.Amber.copy(alpha = 0.72f)
                    info.apCount >= 4 -> NetPulseColors.Coral.copy(alpha = 0.85f)
                    else -> Color(0xFF3E6E9E)
                }

                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(centerX - barWidth / 2f, usableH - barH),
                    size = Size(barWidth, barH),
                    cornerRadius = CornerRadius(4f, 4f)
                )

                if (info.isCurrent) {
                    drawCircle(
                        color = NetPulseColors.Cyan,
                        radius = 3.5f,
                        center = Offset(centerX, usableH + 8f)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            channels.forEach { info ->
                val color = when {
                    info.channel == recommendedChannel -> NetPulseColors.Emerald
                    info.isCurrent -> NetPulseColors.Cyan
                    info.isDfs -> NetPulseColors.Amber
                    else -> NetPulseColors.TextMuted
                }
                Text(
                    text = "${info.channel}",
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = if (info.isCurrent || info.channel == recommendedChannel) FontWeight.Bold else FontWeight.Normal,
                    color = color
                )
            }
        }
    }
}

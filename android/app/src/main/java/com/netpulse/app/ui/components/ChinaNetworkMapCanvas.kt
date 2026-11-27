package com.netpulse.app.ui.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import com.netpulse.app.data.ChinaCityCatalog
import com.netpulse.app.model.ChinaMapData
import com.netpulse.app.model.GeoPoint
import com.netpulse.app.model.MapRouteArc
import com.netpulse.app.model.NetworkEnvironment
import com.netpulse.app.model.RouteKind
import com.netpulse.app.ui.MapCameraMode
import com.netpulse.app.ui.theme.NetPulseColors
import com.netpulse.app.ui.theme.qualityColor
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

private const val CHINA_COS_LAT = 0.819152 // cos(35 deg)
private const val MAP_MIN_LON = 72.5
private const val MAP_MAX_LON = 136.0
private const val MAP_MIN_LAT = 17.0
private const val MAP_MAX_LAT = 54.5

@Composable
fun ChinaNetworkMapCanvas(
    mapData: ChinaMapData?,
    environment: NetworkEnvironment,
    arcs: List<MapRouteArc>,
    cameraMode: MapCameraMode,
    bottomInsetFraction: Float,
    modifier: Modifier = Modifier
) {
    // Interactive pinch-zoom and pan offsets layered cleanly atop animated auto-framing
    var userZoom by remember { mutableFloatStateOf(1f) }
    var userPan by remember { mutableStateOf(Offset.Zero) }

    // Determine target camera focus point & zoom based on cameraMode and highlighted arc
    val focusArc = remember(arcs) {
        arcs.firstOrNull { it.isHighlighted && !it.isPrimary } ?: arcs.firstOrNull { it.isPrimary }
    }

    val (targetCenterLon, targetCenterLat, targetAutoZoom) = remember(cameraMode, focusArc, environment.location) {
        if (cameraMode == MapCameraMode.NATIONAL_VIEW || focusArc == null) {
            Triple(105.0f, 35.5f, 1.0f)
        } else {
            val lonA = focusArc.fromPoint.lon
            val latA = focusArc.fromPoint.lat
            val lonB = focusArc.toPoint.lon
            val latB = focusArc.toPoint.lat
            val midLon = ((lonA + lonB) / 2.0).toFloat()
            val midLat = ((latA + latB) / 2.0).toFloat()
            val distDeg = hypot((lonB - lonA) * CHINA_COS_LAT, latB - latA)
            val zoom = when {
                distDeg < 2.2 -> 3.0f   // e.g., Shanghai -> Hangzhou (Yangtze River Delta zoom!)
                distDeg < 6.0 -> 2.3f   // e.g., Shanghai -> Nanjing / Wuhan
                distDeg < 13.0 -> 1.65f // e.g., Shanghai -> Beijing / Shenzhen
                else -> 1.25f
            }
            Triple(midLon, midLat, zoom)
        }
    }

    val animCenterLon by animateFloatAsState(
        targetValue = targetCenterLon,
        animationSpec = spring(stiffness = Spring.StiffnessVeryLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "camLon"
    )
    val animCenterLat by animateFloatAsState(
        targetValue = targetCenterLat,
        animationSpec = spring(stiffness = Spring.StiffnessVeryLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "camLat"
    )
    val animAutoZoom by animateFloatAsState(
        targetValue = targetAutoZoom,
        animationSpec = spring(stiffness = Spring.StiffnessVeryLow, dampingRatio = Spring.DampingRatioNoBouncy),
        label = "camZoom"
    )

    // Smooth continuous infinite transitions for packet comets, radar sonar & scan sweep
    val infiniteTransition = rememberInfiniteTransition(label = "mapMotion")
    val packetPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "packetPhase"
    )
    val sonarPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sonarPhase"
    )
    val radarAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarAngle"
    )

    // Pre-allocate Android native Paint objects for crisp 60fps city/pill labels
    val cityLabelPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(210, 178, 212, 240)
            textSize = 24f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
    }
    val activeCityPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(255, 234, 248, 255)
            textSize = 28f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
    }
    val pillTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(255, 240, 252, 255)
            textSize = 25f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
    }

    val activeProvinceIds = remember(environment.provinceId, arcs) {
        buildSet {
            add(environment.provinceId)
            arcs.filter { it.isPrimary || it.isHighlighted }.forEach { add(it.toProvinceId) }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .background(NetPulseColors.BgVoid)
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, zoom, _ ->
                    userZoom = (userZoom * zoom).coerceIn(0.6f, 4.5f)
                    userPan = Offset(
                        (userPan.x + pan.x).coerceIn(-size.width * 0.9f, size.width * 0.9f),
                        (userPan.y + pan.y).coerceIn(-size.height * 0.9f, size.height * 0.9f)
                    )
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = {
                        userZoom = 1f
                        userPan = Offset.Zero
                    }
                )
            }
    ) {
        val visibleHeight = size.height * (1f - bottomInsetFraction * 0.55f)
        val viewportCenterX = size.width * 0.5f + userPan.x
        val viewportCenterY = visibleHeight * 0.50f + userPan.y

        val xSpanDeg = (MAP_MAX_LON - MAP_MIN_LON) * CHINA_COS_LAT
        val ySpanDeg = (MAP_MAX_LAT - MAP_MIN_LAT)
        val baseScale = minOf((size.width * 0.92f) / xSpanDeg.toFloat(), (visibleHeight * 0.84f) / ySpanDeg.toFloat())
        val effectiveZoom = (animAutoZoom * userZoom).coerceIn(0.75f, 6.5f)
        val scale = baseScale * effectiveZoom

        fun project(lon: Double, lat: Double): Offset {
            val dx = ((lon - animCenterLon) * CHINA_COS_LAT * scale).toFloat()
            val dy = ((animCenterLat - lat) * scale).toFloat()
            return Offset(viewportCenterX + dx, viewportCenterY + dy)
        }

        fun projectPoint(pt: GeoPoint): Offset = project(pt.lon, pt.lat)

        // 1. Background Ambient Cyber Glow + Tactical Lat/Lon Grid
        val originPos = projectPoint(environment.location)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x2200E5FF), Color(0x0A0B1E34), NetPulseColors.BgVoid),
                center = originPos,
                radius = size.maxDimension * 0.55f
            )
        )

        drawTacticalGrid(
            scale = scale,
            project = ::project
        )

        // Subtle rotating radar sweep anchored at user's city
        drawRadarSweep(originPos, radarAngle, radius = (72f * effectiveZoom).coerceIn(70f, 190f))

        // 2. China 34 Provinces Vector Polygons
        if (mapData != null) {
            val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f), 0f)

            for (province in mapData.provinces) {
                val isOriginProv = province.id == environment.provinceId
                val isTargetProv = province.id in activeProvinceIds && !isOriginProv

                for (ring in province.polygons) {
                    if (ring.size < 3) continue
                    val path = Path()
                    val first = projectPoint(ring[0])
                    path.moveTo(first.x, first.y)
                    for (i in 1 until ring.size) {
                        val pt = projectPoint(ring[i])
                        path.lineTo(pt.x, pt.y)
                    }
                    path.close()

                    // Province fill
                    val fillColor = when {
                        isOriginProv -> Color(0x5000E5FF)
                        isTargetProv -> Color(0x4200FFA3)
                        else -> NetPulseColors.MapLandFill
                    }
                    drawPath(path = path, color = fillColor)

                    // Province contour stroke
                    if (isOriginProv || isTargetProv) {
                        drawPath(
                            path = path,
                            color = (if (isOriginProv) NetPulseColors.Cyan else NetPulseColors.Emerald).copy(alpha = 0.30f),
                            style = Stroke(width = 6f, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = path,
                            color = if (isOriginProv) NetPulseColors.Cyan else NetPulseColors.Emerald,
                            style = Stroke(width = 1.9f, join = StrokeJoin.Round)
                        )
                    } else {
                        drawPath(
                            path = path,
                            color = NetPulseColors.MapBorder.copy(alpha = 0.72f),
                            style = Stroke(width = 1.15f, join = StrokeJoin.Round)
                        )
                    }
                }
            }

            // South China Sea nine-dash line segments
            for ((p0, p1) in mapData.nineDashLine) {
                val a = projectPoint(p0)
                val b = projectPoint(p1)
                drawLine(
                    color = NetPulseColors.MapBorder.copy(alpha = 0.65f),
                    start = a,
                    end = b,
                    strokeWidth = 2.0f,
                    pathEffect = dashEffect,
                    cap = StrokeCap.Round
                )
            }
        }

        // 3. Adaptive LOD City Dots & Crisp Labels
        val activeCityNames = buildSet {
            add(environment.city)
            arcs.filter { it.isPrimary || it.isHighlighted }.forEach { add(it.toCity.substringBefore(" ")) }
        }
        val maxTierToShow = when {
            effectiveZoom >= 2.4f -> 3
            effectiveZoom >= 1.45f -> 2
            else -> 1
        }
        for (city in ChinaCityCatalog.cities) {
            val isActive = city.name in activeCityNames
            if (city.tier > maxTierToShow && !isActive) continue
            val pos = projectPoint(city.location)
            if (pos.x < -40f || pos.x > size.width + 40f || pos.y < -40f || pos.y > size.height + 40f) continue

            val dotRadius = if (isActive) 4.2f else if (city.tier == 1) 2.8f else 2.0f
            val dotColor = if (isActive) NetPulseColors.Cyan else Color(0xFF5D92C4)
            drawCircle(color = dotColor.copy(alpha = 0.35f), radius = dotRadius * 2.1f, center = pos)
            drawCircle(color = dotColor, radius = dotRadius, center = pos)

            // Draw city text label
            val paint = if (isActive) activeCityPaint else cityLabelPaint
            paint.textSize = if (isActive) 28f else if (city.tier == 1) 22f else 19f
            drawContext.canvas.nativeCanvas.drawText(
                city.name,
                pos.x + dotRadius + 7f,
                pos.y + 7f,
                paint
            )
        }

        // 4. Secondary Network Arcs (Probed DNS & Popular Apps)
        for (arc in arcs) {
            if (arc.isPrimary) continue
            val from = projectPoint(arc.fromPoint)
            val to = projectPoint(arc.toPoint)
            val baseColor = when {
                arc.routeKind == RouteKind.SERVICE -> NetPulseColors.Violet
                else -> qualityColor(arc.quality)
            }
            drawNetworkArc(
                from = from,
                to = to,
                color = baseColor,
                isPrimary = false,
                isHighlighted = arc.isHighlighted,
                packetPhase = packetPhase,
                pillLabel = if (arc.isHighlighted) buildArcPillText(arc) else null,
                pillTextPaint = pillTextPaint
            )
        }

        // 5. Primary Active DNS Route Arc (always crisp on top! e.g. 上海 -> 杭州 阿里DNS)
        arcs.firstOrNull { it.isPrimary }?.let { primary ->
            val from = projectPoint(primary.fromPoint)
            val to = projectPoint(primary.toPoint)
            val arcColor = qualityColor(primary.quality)
            drawNetworkArc(
                from = from,
                to = to,
                color = arcColor,
                isPrimary = true,
                isHighlighted = true,
                packetPhase = packetPhase,
                pillLabel = buildArcPillText(primary),
                pillTextPaint = pillTextPaint
            )

            // Destination glowing pulse ring
            val targetPulseR = 8f + 16f * ((sonarPhase + 0.45f) % 1f)
            val targetAlpha = (1f - ((sonarPhase + 0.45f) % 1f)) * 0.65f
            drawCircle(
                color = arcColor.copy(alpha = targetAlpha),
                radius = targetPulseR,
                center = to,
                style = Stroke(width = 2.2f)
            )
            drawCircle(color = arcColor, radius = 6.5f, center = to)
            drawCircle(color = Color.White, radius = 2.8f, center = to)
        }

        // 6. User Origin Sonar Beacon & Reticle (e.g. 上海当前位置)
        val sonarR1 = 10f + 34f * sonarPhase
        val sonarA1 = (1f - sonarPhase) * 0.72f
        val sonarPhase2 = (sonarPhase + 0.5f) % 1f
        val sonarR2 = 10f + 34f * sonarPhase2
        val sonarA2 = (1f - sonarPhase2) * 0.55f

        drawCircle(
            color = NetPulseColors.Cyan.copy(alpha = sonarA1),
            radius = sonarR1,
            center = originPos,
            style = Stroke(width = 2.4f)
        )
        drawCircle(
            color = NetPulseColors.Cyan.copy(alpha = sonarA2),
            radius = sonarR2,
            center = originPos,
            style = Stroke(width = 1.6f)
        )
        // Crosshair reticle ticks around user node
        val tickInner = 11f
        val tickOuter = 18f
        drawLine(NetPulseColors.Cyan.copy(alpha = 0.75f), Offset(originPos.x - tickOuter, originPos.y), Offset(originPos.x - tickInner, originPos.y), 1.6f)
        drawLine(NetPulseColors.Cyan.copy(alpha = 0.75f), Offset(originPos.x + tickInner, originPos.y), Offset(originPos.x + tickOuter, originPos.y), 1.6f)
        drawLine(NetPulseColors.Cyan.copy(alpha = 0.75f), Offset(originPos.x, originPos.y - tickOuter), Offset(originPos.x, originPos.y - tickInner), 1.6f)
        drawLine(NetPulseColors.Cyan.copy(alpha = 0.75f), Offset(originPos.x, originPos.y + tickInner), Offset(originPos.x, originPos.y + tickOuter), 1.6f)

        drawCircle(color = NetPulseColors.Cyan.copy(alpha = 0.35f), radius = 12f, center = originPos)
        drawCircle(color = NetPulseColors.Cyan, radius = 6.5f, center = originPos)
        drawCircle(color = Color.White, radius = 2.8f, center = originPos)
    }
}

private fun buildArcPillText(arc: MapRouteArc): String {
    val msText = arc.latencyMs?.let { "${it}ms" } ?: "探测中"
    val cleanCity = arc.toCity.substringBefore(" ")
    return "$msText · $cleanCity"
}

private fun DrawScope.drawTacticalGrid(
    scale: Float,
    project: (Double, Double) -> Offset
) {
    val step = if (scale > 28f) 2.5 else 5.0
    var lon = 75.0
    while (lon <= 135.0) {
        val p0 = project(lon, 17.0)
        val p1 = project(lon, 54.5)
        if (p0.x in -20f..(size.width + 20f)) {
            drawLine(NetPulseColors.MapGrid, p0, p1, strokeWidth = 1f)
        }
        lon += step
    }
    var lat = 20.0
    while (lat <= 52.5) {
        val p0 = project(72.5, lat)
        val p1 = project(136.0, lat)
        if (p0.y in -20f..(size.height + 20f)) {
            drawLine(NetPulseColors.MapGrid, p0, p1, strokeWidth = 1f)
        }
        lat += step
    }
}

private fun DrawScope.drawRadarSweep(center: Offset, angleDeg: Float, radius: Float) {
    val rad = angleDeg * (PI / 180.0)
    val end = Offset(
        center.x + (cos(rad) * radius).toFloat(),
        center.y + (sin(rad) * radius).toFloat()
    )
    drawCircle(
        color = NetPulseColors.Cyan.copy(alpha = 0.08f),
        radius = radius,
        center = center,
        style = Stroke(width = 1f)
    )
    drawLine(
        brush = Brush.linearGradient(
            colors = listOf(NetPulseColors.Cyan.copy(alpha = 0.32f), Color.Transparent),
            start = center,
            end = end
        ),
        start = center,
        end = end,
        strokeWidth = 2f
    )
}

private fun DrawScope.drawNetworkArc(
    from: Offset,
    to: Offset,
    color: Color,
    isPrimary: Boolean,
    isHighlighted: Boolean,
    packetPhase: Float,
    pillLabel: String?,
    pillTextPaint: Paint
) {
    val dist = hypot(to.x - from.x, to.y - from.y)

    // Same-city orbital loop arc (e.g., Shanghai -> Shanghai edge CDN or Local Router)
    if (dist < 14f) {
        if (!isPrimary && !isHighlighted) return
        val loopRadius = 26f
        val loopCenter = Offset(from.x + loopRadius, from.y - loopRadius * 0.7f)
        drawCircle(
            color = color.copy(alpha = 0.25f),
            radius = loopRadius,
            center = loopCenter,
            style = Stroke(width = 6f)
        )
        drawCircle(
            color = color,
            radius = loopRadius,
            center = loopCenter,
            style = Stroke(width = 2.2f)
        )
        val orbitRad = packetPhase * 2f * PI.toFloat()
        val orbPt = Offset(
            loopCenter.x + cos(orbitRad) * loopRadius,
            loopCenter.y + sin(orbitRad) * loopRadius
        )
        drawCircle(color = Color.White, radius = 4f, center = orbPt)
        if (pillLabel != null) {
            drawFloatingPill(Offset(loopCenter.x, loopCenter.y - loopRadius - 20f), pillLabel, color, pillTextPaint)
        }
        return
    }

    // Elevated quadratic Bezier control point perpendicular to chord
    val midX = (from.x + to.x) * 0.5f
    val midY = (from.y + to.y) * 0.5f
    val dx = to.x - from.x
    val dy = to.y - from.y
    // Always bow slightly upward / northward for elegant globe-hop look
    var nx = -dy / dist
    var ny = dx / dist
    if (ny > 0f) {
        nx = -nx
        ny = -ny
    }
    val lift = (dist * 0.28f).coerceIn(28f, 150f)
    val ctrl = Offset(midX + nx * lift, midY + ny * lift)

    val arcPath = Path().apply {
        moveTo(from.x, from.y)
        quadraticTo(ctrl.x, ctrl.y, to.x, to.y)
    }

    if (isPrimary || isHighlighted) {
        // Outer luminous bloom
        drawPath(
            path = arcPath,
            color = color.copy(alpha = if (isPrimary) 0.24f else 0.18f),
            style = Stroke(width = if (isPrimary) 12f else 8f, cap = StrokeCap.Round)
        )
        // Core neon path
        drawPath(
            path = arcPath,
            brush = Brush.linearGradient(
                colors = listOf(NetPulseColors.Cyan, color),
                start = from,
                end = to
            ),
            style = Stroke(width = if (isPrimary) 3.0f else 2.2f, cap = StrokeCap.Round)
        )

        // Flowing luminous comet packets traveling from -> to
        val cometCount = if (isPrimary) 3 else 2
        for (k in 0 until cometCount) {
            val headT = (packetPhase + k.toFloat() / cometCount) % 1f
            // Multi-step fading comet tail
            for (seg in 0 until 7) {
                val t = (headT - seg * 0.018f).coerceIn(0f, 1f)
                if (headT - seg * 0.018f < 0f) continue
                val pt = quadBezierPoint(from, ctrl, to, t)
                val alpha = (1f - seg / 7f) * (if (isPrimary) 0.95f else 0.8f)
                val rad = (if (isPrimary) 5.2f else 4.0f) * (1f - seg * 0.1f)
                drawCircle(color = color.copy(alpha = alpha * 0.55f), radius = rad * 1.7f, center = pt)
                drawCircle(color = Color.White.copy(alpha = alpha), radius = rad * 0.72f, center = pt)
            }
        }

        // Midpoint latency HUD pill
        if (pillLabel != null) {
            val apex = quadBezierPoint(from, ctrl, to, 0.5f)
            drawFloatingPill(Offset(apex.x, apex.y - 24f), pillLabel, color, pillTextPaint)
        }
    } else {
        // Ambient secondary telemetry route
        drawPath(
            path = arcPath,
            color = color.copy(alpha = 0.20f),
            style = Stroke(
                width = 1.25f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), phase = -packetPhase * 32f)
            )
        )
        drawCircle(color = color.copy(alpha = 0.55f), radius = 3.0f, center = to)
    }
}

private fun DrawScope.drawFloatingPill(
    center: Offset,
    text: String,
    accent: Color,
    textPaint: Paint
) {
    val textWidth = textPaint.measureText(text)
    val padX = 18f
    val pillW = textWidth + padX * 2
    val pillH = 38f
    val left = (center.x - pillW / 2f).coerceIn(12f, (size.width - pillW - 12f).coerceAtLeast(12f))
    val top = (center.y - pillH / 2f).coerceIn(16f, (size.height - pillH - 16f).coerceAtLeast(16f))

    drawRoundRect(
        color = Color(0xE607111F),
        topLeft = Offset(left, top),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(pillH / 2f, pillH / 2f)
    )
    drawRoundRect(
        color = accent.copy(alpha = 0.85f),
        topLeft = Offset(left, top),
        size = Size(pillW, pillH),
        cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
        style = Stroke(width = 1.6f)
    )
    textPaint.color = accent.toArgb()
    drawContext.canvas.nativeCanvas.drawText(
        text,
        left + pillW / 2f,
        top + pillH * 0.68f,
        textPaint
    )
}

private fun quadBezierPoint(p0: Offset, p1: Offset, p2: Offset, t: Float): Offset {
    val inv = 1f - t
    val x = inv * inv * p0.x + 2f * inv * t * p1.x + t * t * p2.x
    val y = inv * inv * p0.y + 2f * inv * t * p1.y + t * t * p2.y
    return Offset(x, y)
}

package com.netpulse.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.netpulse.app.model.GeoPoint
import com.netpulse.app.model.MapRouteArc
import com.netpulse.app.model.NetworkEnvironment
import com.netpulse.app.model.NetworkTransportType
import com.netpulse.app.model.ProbeQuality
import com.netpulse.app.model.RouteKind
import com.netpulse.app.ui.components.ChinaNetworkMapCanvas
import com.netpulse.app.ui.components.OneClickOptimizeButton
import com.netpulse.app.ui.theme.NetPulseColors
import com.netpulse.app.ui.theme.NetPulseTheme

@Preview(name = "NetPulse Map & Route", showBackground = true, backgroundColor = 0xFF050911, widthDp = 412, heightDp = 892)
@Composable
fun NetPulseMapPreview() {
    val sampleEnv = NetworkEnvironment(
        isConnected = true,
        transportType = NetworkTransportType.WIFI,
        localIpv4 = "192.168.1.108",
        publicIp = "101.88.142.36",
        isp = "中国电信",
        province = "上海",
        provinceId = "SH",
        city = "上海",
        location = GeoPoint(121.47, 31.23),
        activeDnsIp = "223.5.5.5",
        activeDnsName = "阿里公共 DNS",
        activeDnsCity = "杭州",
        activeDnsProvinceId = "ZJ",
        activeDnsLocation = GeoPoint(120.15, 30.27),
        wifiSsid = "Home-5G",
        wifiRssiDbm = -54,
        linkSpeedMbps = 866
    )
    val sampleArcs = listOf(
        MapRouteArc(
            id = "active_dns",
            label = "阿里公共 DNS",
            fromCity = "上海",
            fromPoint = GeoPoint(121.47, 31.23),
            toCity = "杭州",
            toPoint = GeoPoint(120.15, 30.27),
            toProvinceId = "ZJ",
            latencyMs = 12,
            quality = ProbeQuality.EXCELLENT,
            isPrimary = true,
            isHighlighted = true,
            routeKind = RouteKind.ACTIVE_DNS
        ),
        MapRouteArc(
            id = "dns_dnspod",
            label = "腾讯 DNSPod",
            fromCity = "上海",
            fromPoint = GeoPoint(121.47, 31.23),
            toCity = "深圳",
            toPoint = GeoPoint(114.06, 22.54),
            toProvinceId = "GD",
            latencyMs = 28,
            quality = ProbeQuality.EXCELLENT,
            isPrimary = false,
            isHighlighted = false,
            routeKind = RouteKind.DNS
        )
    )
    NetPulseTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(NetPulseColors.BgVoid)
        ) {
            ChinaNetworkMapCanvas(
                mapData = null,
                environment = sampleEnv,
                arcs = sampleArcs,
                cameraMode = MapCameraMode.ROUTE_FOCUS,
                bottomInsetFraction = 0.45f
            )
            Box(modifier = Modifier.padding(16.dp)) {
                OneClickOptimizeButton(
                    isOptimizing = false,
                    isTunnelActive = true,
                    activeServerLabel = "阿里公共 DNS (223.5.5.5)",
                    onOptimizeClick = {},
                    onDisconnectClick = {}
                )
            }
        }
    }
}

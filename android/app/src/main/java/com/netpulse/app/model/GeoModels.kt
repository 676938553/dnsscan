package com.netpulse.app.model

data class GeoPoint(
    val lon: Double,
    val lat: Double
)

data class GeoBounds(
    val minLon: Double,
    val maxLon: Double,
    val minLat: Double,
    val maxLat: Double
)

data class ProvinceGeometry(
    val id: String,
    val name: String,
    val shortName: String,
    val center: GeoPoint,
    val polygons: List<List<GeoPoint>>
)

data class CityNode(
    val name: String,
    val provinceId: String,
    val provinceName: String,
    val location: GeoPoint,
    val tier: Int = 2, // 1 = Major hub / direct municipality, 2 = Provincial capital, 3 = Prefecture city
    val aliases: List<String> = emptyList()
)

data class ChinaMapData(
    val bounds: GeoBounds,
    val provinces: List<ProvinceGeometry>,
    val nineDashLine: List<Pair<GeoPoint, GeoPoint>>
)

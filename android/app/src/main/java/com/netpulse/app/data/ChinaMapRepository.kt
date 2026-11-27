package com.netpulse.app.data

import android.content.Context
import com.netpulse.app.model.ChinaMapData
import com.netpulse.app.model.GeoBounds
import com.netpulse.app.model.GeoPoint
import com.netpulse.app.model.ProvinceGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

class ChinaMapRepository(private val context: Context) {

    @Volatile
    private var cached: ChinaMapData? = null

    suspend fun loadMapData(): ChinaMapData = withContext(Dispatchers.IO) {
        cached?.let { return@withContext it }

        val jsonText = context.assets.open("china_provinces.json")
            .bufferedReader()
            .use { it.readText() }

        val parsed = parseMapJson(jsonText)
        cached = parsed
        parsed
    }

    companion object {
        fun parseMapJson(jsonText: String): ChinaMapData {
            val root = JSONObject(jsonText)
            val boundsObj = root.getJSONObject("bounds")
            val bounds = GeoBounds(
                minLon = boundsObj.getDouble("minLon"),
                maxLon = boundsObj.getDouble("maxLon"),
                minLat = boundsObj.getDouble("minLat"),
                maxLat = boundsObj.getDouble("maxLat")
            )

            val provincesArr = root.getJSONArray("provinces")
            val provinces = ArrayList<ProvinceGeometry>(provincesArr.length())
            for (i in 0 until provincesArr.length()) {
                val pObj = provincesArr.getJSONObject(i)
                val centerArr = pObj.getJSONArray("center")
                val center = GeoPoint(centerArr.getDouble(0), centerArr.getDouble(1))

                val polysArr = pObj.getJSONArray("polygons")
                val polygons = ArrayList<List<GeoPoint>>(polysArr.length())
                for (j in 0 until polysArr.length()) {
                    val ringArr = polysArr.getJSONArray(j)
                    val ring = ArrayList<GeoPoint>(ringArr.length())
                    for (k in 0 until ringArr.length()) {
                        val ptArr = ringArr.getJSONArray(k)
                        ring.add(GeoPoint(ptArr.getDouble(0), ptArr.getDouble(1)))
                    }
                    polygons.add(ring)
                }

                provinces.add(
                    ProvinceGeometry(
                        id = pObj.getString("id"),
                        name = pObj.getString("name"),
                        shortName = pObj.getString("shortName"),
                        center = center,
                        polygons = polygons
                    )
                )
            }

            val nineDash = ArrayList<Pair<GeoPoint, GeoPoint>>()
            if (root.has("nineDashLine")) {
                val dashArr = root.getJSONArray("nineDashLine")
                for (i in 0 until dashArr.length()) {
                    val seg = dashArr.getJSONArray(i)
                    val p0 = seg.getJSONArray(0)
                    val p1 = seg.getJSONArray(1)
                    nineDash.add(
                        GeoPoint(p0.getDouble(0), p0.getDouble(1)) to
                            GeoPoint(p1.getDouble(0), p1.getDouble(1))
                    )
                }
            }

            return ChinaMapData(
                bounds = bounds,
                provinces = provinces,
                nineDashLine = nineDash
            )
        }
    }
}

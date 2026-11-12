package com.example.hikingapp

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import java.io.IOException
import kotlin.math.cos

const val USGS_TRAILS_URL = "https://carto.nationalmap.gov/arcgis/rest/services/transportation/MapServer/37"

suspend fun usgsTrails(center: Coordinates, radius: Double): List<Trail> {
    val lat = radius / 111_320
    val lon = lat / cos(Math.toRadians(center.latitude)).coerceAtLeast(0.1)
    val url = "$USGS_TRAILS_URL/query".toHttpUrl().newBuilder()
        .addQueryParameter("where", "trailtype = 'Terra Trail' AND (hikerpedestrian IS NULL OR hikerpedestrian <> 'N') AND (name IS NOT NULL OR maplabel IS NOT NULL)")
        .addQueryParameter("geometry", "${center.longitude - lon},${center.latitude - lat},${center.longitude + lon},${center.latitude + lat}")
        .addQueryParameter("geometryType", "esriGeometryEnvelope").addQueryParameter("inSR", "4326")
        .addQueryParameter("spatialRel", "esriSpatialRelIntersects").addQueryParameter("outSR", "4326")
        .addQueryParameter("outFields", "permanentidentifier,name,maplabel,trailsurface,sourceoriginator,sourcefeatureid,seasonopen")
        .addQueryParameter("returnGeometry", "true").addQueryParameter("resultRecordCount", "2000")
        .addQueryParameter("f", "json").build()
    val json = JSONObject(TrailNetwork.search(url.toString()))
    if (json.has("error") || json.optBoolean("exceededTransferLimit")) throw IOException("Choose a smaller map area.")
    val features = json.getJSONArray("features")
    return (0 until features.length()).mapNotNull { index ->
        val feature = features.getJSONObject(index)
        val attributes = feature.getJSONObject("attributes")
        val name = attributes.textOrNull("name") ?: attributes.textOrNull("maplabel") ?: return@mapNotNull null
        val paths = feature.optJSONObject("geometry")?.optJSONArray("paths") ?: return@mapNotNull null
        val segments = List(paths.length()) { path -> paths.getJSONArray(path).let { points ->
            List(points.length()) { point -> points.getJSONArray(point).let { Coordinates(it.getDouble(1), it.getDouble(0)) } }
        } }.filter { it.size >= 2 && it.all { point -> point.latitude in -85.0..85.0 && point.longitude in -180.0..180.0 } }
        val nearest = segments.flatten().minByOrNull { it.distanceTo(center) } ?: return@mapNotNull null
        Trail("usgs/${attributes.getString("permanentidentifier")}", name, nearest.latitude, nearest.longitude,
            "Mapped trail segment", segments = segments, hasGaps = segments.size > 1,
            surface = attributes.textOrNull("trailsurface")?.takeUnless { it == "Unknown" },
            operator = attributes.textOrNull("sourceoriginator"),
            description = listOfNotNull(attributes.textOrNull("seasonopen")?.let { "Season: $it" },
                "Public access has not been assessed in the source data.".takeIf {
                    attributes.optString("sourcefeatureid").contains("Not Assessed for Public", true)
                }).joinToString("\n").ifEmpty { null })
    }.distinctBy { it.name to it.segments }
}

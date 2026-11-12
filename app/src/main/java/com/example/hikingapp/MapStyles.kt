package com.example.hikingapp

import org.maplibre.android.maps.Style
import android.content.Context
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody

const val STANDARD_MAP_STYLE = "https://tiles.openfreemap.org/styles/liberty"

val MapType.styleUrl get() = when (this) {
    MapType.STANDARD -> STANDARD_MAP_STYLE
    MapType.TOPOGRAPHIC -> "https://trailbound.invalid/maps/topographic.json"
    MapType.SATELLITE -> "https://trailbound.invalid/maps/satellite.json"
}

fun MapType.mapStyle(): Style.Builder = Style.Builder().fromUri(styleUrl)

fun mapHttpClient(context: Context) = TrailNetwork.mapClient.newBuilder().addInterceptor { chain ->
    val request = chain.request()
    if (request.url.host == "trailbound.invalid") {
        val json = context.assets.open(request.url.encodedPath.removePrefix("/")).bufferedReader().use { it.readText() }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
            .header("Cache-Control", "max-age=31536000")
            .body(json.toResponseBody("application/json".toMediaType())).build()
    } else chain.proceed(request)
}.build()

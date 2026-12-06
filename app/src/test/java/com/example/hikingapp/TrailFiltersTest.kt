package com.example.hikingapp

import org.junit.Assert.assertEquals
import org.junit.Test

class TrailFiltersTest {
    @Test
    fun shortPathFilterPreservesHikingRoutesAndPersonalTrails() {
        val short = trail("short", 200.0)
        val saved = trail("saved", 100.0)
        val downloaded = trail("downloaded", 150.0)
        val hikingRoute = trail("hike", 250.0).copy(kind = "Hiking route")
        val unknownLength = trail("unknown", 0.0).copy(segments = emptyList())
        val long = trail("long", 800.0)
        val trails = listOf(short, saved, downloaded, hikingRoute, unknownLength, long)
        val downloads = setOf(downloaded.id)
        val savedIds = setOf(saved.id)

        assertEquals(trails.drop(1), filterTrails(trails, TrailFilters(), "", null, downloads, savedIds))
        assertEquals(trails, filterTrails(trails, TrailFilters(showShortPaths = true), "", null, downloads, savedIds))
        assertEquals(listOf(downloaded), filterTrails(trails, TrailFilters(downloadedOnly = true), "", null, downloads, savedIds))
    }

    private fun trail(name: String, meters: Double) = Trail(
        "way/$name", name, 40.0, -105.0, "Mapped trail segment",
        segments = listOf(listOf(Coordinates(40.0, -105.0), Coordinates(40.0 + meters / 111_195, -105.0)))
    )
}

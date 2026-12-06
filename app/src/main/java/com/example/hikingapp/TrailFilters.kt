package com.example.hikingapp

internal const val SHORT_PATH_METERS = 400.0

enum class TrailSort(val label: String) {
    NEAREST("Nearest to me"), SHORTEST("Shortest"), EASIEST("Easiest"), LEAST_ELEVATION("Least elevation gain")
}

data class TrailFilters(
    val sort: TrailSort = TrailSort.NEAREST,
    val difficulty: Difficulty? = null,
    val length: Int = 0,
    val distance: Int = 0,
    val downloadedOnly: Boolean = false,
    val routeType: RouteType? = null,
    val showShortPaths: Boolean = false
) {
    val count get() = listOf(difficulty != null, length != 0, distance != 0, downloadedOnly, routeType != null, showShortPaths).count { it }
    val radiusMeters get() = listOf(null, 5.0, 10.0, 25.0, 50.0)[distance]?.times(1609.344)
}

fun filterTrails(
    trails: List<Trail>,
    filters: TrailFilters,
    query: String,
    location: Coordinates?,
    downloaded: Set<String> = emptySet(),
    saved: Set<String> = emptySet()
): List<Trail> {
    val distances = if (location != null) trails.associate { it.id to it.distanceFrom(location) } else emptyMap()
    val filtered = trails.filter { trail ->
        val miles = trail.lengthMeters?.div(1609.344)
        val headDistance = distances[trail.id]
        val shortPath = trail.kind == "Mapped trail segment" && (trail.lengthMeters ?: Double.POSITIVE_INFINITY) < SHORT_PATH_METERS
        trail.name.contains(query.trim(), ignoreCase = true) &&
            (filters.showShortPaths || !shortPath || trail.id in saved || trail.id in downloaded) &&
            (filters.difficulty == null || trail.difficulty == filters.difficulty) &&
            (filters.routeType == null || trail.resolvedRouteType == filters.routeType) &&
            (!filters.downloadedOnly || trail.id in downloaded) &&
            (filters.radiusMeters == null || (headDistance != null && headDistance <= filters.radiusMeters!!)) &&
            when (filters.length) {
                1 -> miles != null && miles < 2
                2 -> miles != null && miles >= 2 && miles < 5
                3 -> miles != null && miles >= 5 && miles < 10
                4 -> miles != null && miles >= 10
                else -> true
            }
    }
    return when (filters.sort) {
        TrailSort.NEAREST -> filtered.sortedBy { distances[it.id] ?: Double.MAX_VALUE }
        TrailSort.SHORTEST -> filtered.sortedBy { it.lengthMeters ?: Double.MAX_VALUE }
        TrailSort.EASIEST -> filtered.sortedBy { it.difficulty?.ordinal ?: Int.MAX_VALUE }
        TrailSort.LEAST_ELEVATION -> filtered.sortedBy { it.gain ?: Double.MAX_VALUE }
    }
}

package com.example.hikingapp

enum class TrailSort(val label: String) {
    NEAREST("Nearest trailhead"), SHORTEST("Shortest"), EASIEST("Easiest"), LEAST_ELEVATION("Least elevation gain")
}

data class TrailFilters(
    val sort: TrailSort = TrailSort.NEAREST,
    val difficulty: Difficulty? = null,
    val length: Int = 0,
    val distance: Int = 0,
    val downloadedOnly: Boolean = false,
    val routeType: RouteType? = null
) {
    val count get() = listOf(difficulty != null, length != 0, distance != 0, downloadedOnly, routeType != null).count { it }
    val radiusMeters get() = listOf(null, 5.0, 10.0, 25.0, 50.0)[distance]?.times(1609.344)
}

fun filterTrails(trails: List<Trail>, filters: TrailFilters, query: String, location: Coordinates?): List<Trail> {
    val filtered = trails.filter { trail ->
        val miles = trail.lengthMeters?.div(1609.344)
        val headDistance = location?.let { here -> trail.trailhead?.let { here.distanceTo(it) } }
        trail.name.contains(query.trim(), ignoreCase = true) &&
            (filters.difficulty == null || trail.difficulty == filters.difficulty) &&
            (filters.routeType == null || trail.routeType == filters.routeType) &&
            !filters.downloadedOnly &&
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
        TrailSort.NEAREST -> filtered.sortedWith(compareBy<Trail> {
            location?.let { here -> it.trailhead?.let { head -> here.distanceTo(head) } } ?: Double.MAX_VALUE
        }.thenBy { location?.distanceTo(it.coordinates) ?: Double.MAX_VALUE })
        TrailSort.SHORTEST -> filtered.sortedBy { it.lengthMeters ?: Double.MAX_VALUE }
        TrailSort.EASIEST -> filtered.sortedBy { it.difficulty?.ordinal ?: Int.MAX_VALUE }
        TrailSort.LEAST_ELEVATION -> filtered.sortedBy { it.elevationGain ?: Double.MAX_VALUE }
    }
}

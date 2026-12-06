package com.example.hikingapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrailRouteTypeTest {
    private val start = Coordinates(40.0, -105.0)
    private val north = Coordinates(40.004, -105.0)
    private val northeast = Coordinates(40.004, -104.996)
    private val east = Coordinates(40.0, -104.996)

    @Test
    fun eachFilterIncludesOnlyItsMappedRouteShape() {
        val loop = trail("loop", listOf(start, north, northeast, east, start))
        val outAndBack = trail("return", listOf(start, north, northeast, north, start))
        val pointToPoint = trail("linear", listOf(start, north, northeast))
        val trails = listOf(loop, outAndBack, pointToPoint)

        assertEquals(listOf(loop), filterTrails(trails, TrailFilters(routeType = RouteType.LOOP), "", null))
        assertEquals(listOf(outAndBack), filterTrails(trails, TrailFilters(routeType = RouteType.OUT_AND_BACK), "", null))
        assertEquals(listOf(pointToPoint), filterTrails(trails, TrailFilters(routeType = RouteType.POINT_TO_POINT), "", null))
        assertEquals(trails, filterTrails(trails, TrailFilters(), "", null))
    }

    @Test
    fun aRetracedPathCorrectsAnOldLoopLabelWithUnevenPointSpacing() {
        val halfway = start.interpolateTo(north, 0.5)
        val cached = trail("cached", listOf(start, halfway, north, northeast, north, start)).copy(routeType = RouteType.LOOP)

        assertEquals(RouteType.OUT_AND_BACK, cached.resolvedRouteType)
        assertEquals("Out-and-back", trailSummary(cached))
    }

    @Test
    fun aLoopWithASharedApproachKeepsItsLoopLabel() {
        val approach = Coordinates(39.98, -105.0)
        val loop = trail("loop", listOf(approach, start, north, northeast, east, start, approach))

        assertEquals(RouteType.LOOP, loop.resolvedRouteType)
    }

    @Test
    fun incompleteAndPointOnlyTrailsRemainVisibleWithAnyRouteType() {
        val gapped = trail("partial", listOf(start, north)).copy(hasGaps = true)
        val multipart = trail("multipart", listOf(start, north)).copy(
            segments = listOf(listOf(start, north), listOf(northeast, east))
        )
        val point = trail("head", listOf(start))
        val trails = listOf(gapped, multipart, point)

        trails.forEach { assertNull(it.resolvedRouteType) }
        assertEquals(trails, filterTrails(trails, TrailFilters(), "", null))
        assertEquals(emptyList<Trail>(), filterTrails(trails, TrailFilters(routeType = RouteType.POINT_TO_POINT), "", null))
    }

    @Test
    fun repeatedRouteMembersPreserveTheMappedReturnLeg() {
        val members = listOf(listOf(north, start), listOf(north, northeast),
            listOf(northeast, north), listOf(start, north))
        val joined = joinRouteSegments(members)
        val trail = trail("relation", joined.single())

        assertEquals(listOf(start, north, northeast, north, start), trail.path)
        assertEquals(RouteType.OUT_AND_BACK, trail.resolvedRouteType)
    }

    @Test
    fun disconnectedMembersStaySeparate() {
        val members = listOf(listOf(start, north), listOf(northeast, east))

        assertEquals(members, joinRouteSegments(members))
    }

    private fun trail(name: String, path: List<Coordinates>) = Trail(
        "way/$name", name, start.latitude, start.longitude, "Hiking route", segments = listOf(path)
    )
}

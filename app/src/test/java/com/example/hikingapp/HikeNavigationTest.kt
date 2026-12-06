package com.example.hikingapp

import kotlin.math.ceil
import kotlin.math.cos
import org.junit.Assert.*
import org.junit.Test

class HikeNavigationTest {
    @Test
    fun mappedTrailheadOrientsTheRouteAndItsFinishSection() {
        val first = point(0.0)
        val head = point(450.0)
        val route = trail(listOf(first, head), head).navigationRoute!!

        assertEquals(head, route.start)
        assertEquals(head, route.path.first())
        assertEquals(first, route.end)
        assertEquals(first, route.finishSection().last())
        assertTrue(pathLength(route.finishSection()) in 75.0..85.0)
        assertFalse(route.advance(HikeProgress(), fix(first), 0.0).reachedStart)
        assertTrue(route.advance(HikeProgress(), fix(head), 0.0).reachedStart)
    }

    @Test
    fun finishRequiresFollowingTheRouteAndAnAccurateFixNearTheEnd() {
        val route = trail(listOf(point(0.0), point(450.0))).navigationRoute!!
        val started = route.advance(HikeProgress(), fix(route.start), 0.0)
        val jumped = route.advance(started, fix(point(450.0)), 450.0)
        assertEquals(TrailEnd.AHEAD, jumped.end)

        val progress = (20..400 step 20).fold(started) { previous, meters ->
            route.advance(previous, fix(point(meters.toDouble())), meters.toDouble())
        }
        assertEquals(TrailEnd.AHEAD, route.advance(progress, fix(point(445.0, 40.0)), 450.0).end)
        assertEquals(TrailEnd.AHEAD, route.advance(progress, fix(point(450.0), 35f), 450.0).end)
        assertEquals(TrailEnd.REACHED, route.advance(progress, fix(point(440.0)), 440.0).end)
    }

    @Test
    fun closedLoopUsesTheMappedEntranceAndPromptsOnlyAfterReturning() {
        val corner = point(0.0)
        val head = point(120.0, 55.0)
        val route = trail(listOf(corner, point(120.0), point(120.0, 120.0), point(0.0, 120.0), corner), head)
            .navigationRoute!!

        assertEquals(head, route.start)
        assertTrue(route.path.first().distanceTo(head) < 1.0)
        assertEquals(route.path.first(), route.end)
        val started = route.advance(HikeProgress(), fix(head), 0.0)
        assertEquals(TrailEnd.AHEAD, route.advance(started, fix(head), 0.0).end)
        val arrived = follow(route)
        assertEquals(TrailEnd.REACHED, arrived.end)

        val continued = arrived.copy(end = TrailEnd.ACKNOWLEDGED)
        assertEquals(continued, route.advance(continued, fix(head), 1_000.0))
    }

    @Test
    fun loopAlsoRecognizesReturningInTheOppositeDirection() {
        val start = point(0.0)
        val route = trail(listOf(start, point(100.0), point(100.0, 100.0), point(0.0, 100.0), start))
            .navigationRoute!!

        val arrived = follow(route, reversed = true)
        assertTrue(arrived.reversed)
        assertEquals(TrailEnd.REACHED, arrived.end)
        assertEquals(start, route.finishSection(reversed = true).last())
        assertTrue(route.finishSection(reversed = true).first().longitude > start.longitude)
    }

    @Test
    fun overlappingOutAndBackTracksProgressThroughTheReturnLeg() {
        val start = point(0.0)
        val route = trail(listOf(start, point(220.0), start)).navigationRoute!!

        assertEquals(TrailEnd.REACHED, follow(route).end)
    }

    @Test
    fun disconnectedRouteStillGuidesToItsStart() {
        val head = point(0.0)
        val route = trail(listOf(head, point(120.0)), head).copy(
            hasGaps = true,
            segments = listOf(listOf(head, point(120.0)), listOf(point(200.0), point(400.0)))
        ).navigationRoute!!

        assertTrue(route.advance(HikeProgress(), fix(head), 0.0).reachedStart)
        assertTrue(route.finishSection().isEmpty())
        assertNull(route.end)
    }

    @Test
    fun headingFiltersSmallChangesAndWrapsThroughNorth() {
        assertEquals(10.0, shortestTurn(355.0, 5.0), 0.001)
        assertEquals(-10.0, shortestTurn(5.0, 355.0), 0.001)
        assertEquals(355f, smoothHeading(355f, 357f), 0.001f)
        assertEquals(359f, smoothHeading(355f, 5f), 0.001f)
        assertEquals(64.8f, smoothHeading(0f, 90f), 0.001f)
    }

    private fun follow(route: HikeRoute, reversed: Boolean = false): HikeProgress {
        var progress = route.advance(HikeProgress(), fix(route.start), 0.0)
        var walked = 0.0
        for ((from, to) in route.pathFor(reversed).zipWithNext()) {
            val length = from.distanceTo(to)
            val steps = ceil(length / 18).toInt()
            for (step in 1..steps) {
                walked += length / steps
                progress = route.advance(progress, fix(from.interpolateTo(to, step.toDouble() / steps)), walked)
            }
        }
        return progress
    }

    private fun trail(path: List<Coordinates>, head: Coordinates? = null) = Trail(
        "way/1", "Test trail", path.first().latitude, path.first().longitude, "Hiking route",
        segments = listOf(path), trailhead = head
    )

    private fun fix(point: Coordinates, accuracy: Float = 5f) = LocationFix(point, accuracy, 0)

    private fun point(east: Double, north: Double = 0.0): Coordinates {
        val metersPerDegree = Math.PI * 6_371_000 / 180
        return Coordinates(40 + north / metersPerDegree, -105 + east / (metersPerDegree * cos(Math.toRadians(40.0))))
    }
}

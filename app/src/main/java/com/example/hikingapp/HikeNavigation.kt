package com.example.hikingapp

import kotlin.math.abs

enum class TrailEnd { AHEAD, REACHED, ACKNOWLEDGED }

data class HikeProgress(
    val distanceAtStart: Double? = null,
    val furthestMeters: Double = 0.0,
    val end: TrailEnd = TrailEnd.AHEAD,
    val reversed: Boolean = false
) {
    val reachedStart get() = distanceAtStart != null
}

internal class HikeRoute private constructor(
    val start: Coordinates,
    val path: List<Coordinates>
) {
    val end = path.lastOrNull()
    private val length = pathLength(path)
    private val closed = path.size > 2 && path.first() == end
    private val reversePath = path.asReversed()
    private val startRadius = if (end == null) 30.0 else (length * 0.12).coerceIn(10.0, 30.0)
    private val endRadius = minOf(30.0, length * 0.12)
    private val forwardFinish by lazy { finishingSection(path) }
    private val reverseFinish by lazy { finishingSection(reversePath) }

    fun pathFor(reversed: Boolean) = if (reversed) reversePath else path

    fun finishSection(reversed: Boolean = false) = if (reversed) reverseFinish else forwardFinish

    private fun finishingSection(points: List<Coordinates>) =
        if (points.isEmpty()) emptyList() else splitPath(points, length - minOf(100.0, length * 0.18)).second

    fun advance(progress: HikeProgress, fix: LocationFix, recordedDistance: Double): HikeProgress {
        if (fix.accuracy !in 0.1f..25f || progress.end != TrailEnd.AHEAD) return progress
        val distanceAtStart = progress.distanceAtStart
        if (distanceAtStart == null) {
            val distanceToStart = minOf(start.distanceTo(fix.point), path.firstOrNull()?.distanceTo(fix.point) ?: Double.MAX_VALUE)
            return if (distanceToStart <= startRadius) progress.copy(distanceAtStart = recordedDistance) else progress
        }
        if (end == null) return progress

        val walked = (recordedDistance - distanceAtStart).coerceAtLeast(0.0)
        var reversed = progress.reversed
        var projection = routeProgress(pathFor(reversed), fix.point, near = progress.furthestMeters) ?: return progress
        if (closed && walked >= 10 && progress.furthestMeters < minOf(60.0, length * 0.25)) {
            val other = routeProgress(pathFor(!reversed), fix.point, near = 0.0)
            if (other != null && other.first + maxOf(5.0, fix.accuracy / 2.0) < projection.first) {
                reversed = !reversed
                projection = other
            }
        }
        val previous = if (reversed == progress.reversed) progress.furthestMeters else 0.0
        val furthest = if (projection.first <= startRadius) {
            maxOf(previous, minOf(length - projection.second, walked * 1.3 + startRadius))
        } else previous
        val arrived = walked >= length * 0.65 && furthest >= length - endRadius &&
            fix.accuracy <= endRadius && projection.first <= endRadius && fix.point.distanceTo(end) <= endRadius
        return progress.copy(furthestMeters = furthest, end = if (arrived) TrailEnd.REACHED else TrailEnd.AHEAD, reversed = reversed)
    }

    companion object {
        fun from(trail: Trail): HikeRoute? {
            val path = trail.path.takeIf { !trail.hasGaps && trail.canNavigate }.orEmpty()
            val head = trail.trailhead
            val oriented = when {
                path.isEmpty() || head == null -> path
                path.first() == path.last() -> {
                    val remaining = routeProgress(path, head)?.takeIf { it.first <= 60 }?.second
                    if (remaining == null) path else {
                        val (before, after) = splitPath(path, pathLength(path) - remaining)
                        after + before.drop(1)
                    }
                }
                head.distanceTo(path.last()) < head.distanceTo(path.first()) -> path.asReversed()
                else -> path
            }
            val first = oriented.firstOrNull()
            val start = head?.takeIf { first == null || it.distanceTo(first) <= 60 }
                ?: first ?: trail.segments.firstOrNull { it.size >= 2 }?.first() ?: return null
            return HikeRoute(start, oriented)
        }
    }
}

private fun splitPath(path: List<Coordinates>, atMeters: Double): Pair<List<Coordinates>, List<Coordinates>> {
    var remaining = atMeters
    for (index in 1..path.lastIndex) {
        if (remaining <= 0) return path.take(index) to path.drop(index - 1)
        val a = path[index - 1]
        val b = path[index]
        val segment = a.distanceTo(b)
        if (remaining < segment) {
            val split = a.interpolateTo(b, remaining / segment)
            return (path.take(index) + split) to (listOf(split) + path.drop(index))
        }
        remaining -= segment
    }
    return path to listOf(path.last())
}

internal fun Coordinates.interpolateTo(other: Coordinates, fraction: Double) = Coordinates(
    latitude + (other.latitude - latitude) * fraction,
    (longitude + shortestTurn(longitude, other.longitude) * fraction + 540) % 360 - 180
)

internal fun shortestTurn(from: Double, to: Double) = ((to - from + 180) % 360 + 360) % 360 - 180

internal fun smoothHeading(previous: Float?, bearing: Float): Float {
    val normalized = ((bearing % 360) + 360) % 360
    if (previous == null) return normalized
    val turn = shortestTurn(previous.toDouble(), normalized.toDouble())
    if (abs(turn) < 4) return previous
    val weight = if (abs(turn) >= 50) 0.72 else 0.4
    return ((previous + turn * weight + 360) % 360).toFloat()
}

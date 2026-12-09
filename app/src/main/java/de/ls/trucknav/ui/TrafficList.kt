package de.ls.trucknav.ui

import de.ls.trucknav.model.GeoPoint
import de.ls.trucknav.model.TrafficSource
import de.ls.trucknav.model.TrafficWarning
import de.ls.trucknav.util.bearingDegrees
import de.ls.trucknav.util.distanceAndAlongToPolylineMeters
import de.ls.trucknav.util.distanceMeters
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sqrt

/** Obergrenze der in der Verkehrsliste angezeigten Meldungen. */
internal const val MAX_TRAFFIC_ENTRIES = 40

/**
 * Vereinigt die Meldungen der Quellen. Meldungen anderer Quellen, die sehr
 * nah an einer bereits vorhandenen Meldung liegen, gelten als Dublette und
 * werden verworfen. Die Reihenfolge ist: Autobahn GmbH, TomTom, OSM.
 */
internal fun mergeTraffic(
    autobahn: List<TrafficWarning>,
    tomtom: List<TrafficWarning>,
    osm: List<TrafficWarning>,
): List<TrafficWarning> {
    val result = ArrayList<TrafficWarning>(autobahn.size + tomtom.size + osm.size)

    fun add(list: List<TrafficWarning>, duplicateDistance: Double, source: TrafficSource) {
        for (warning in list) {
            if (result.any { it.source == source && it.id == warning.id }) continue
            if (duplicateDistance > 0 && result.any { existing ->
                    existing.source != source &&
                        distanceMeters(existing.point, warning.point) <= duplicateDistance
                }
            ) {
                continue
            }
            result.add(warning)
        }
    }

    add(autobahn, 0.0, TrafficSource.AUTOBAHN)
    add(tomtom, 250.0, TrafficSource.TOMTOM)
    add(osm, 150.0, TrafficSource.OSM)
    return result
}

/**
 * Eine Verkehrsmeldung auf der Route samt ihrer Lage: Strecke vom Routenstart
 * bis zur Meldung und – wenn eine Position bekannt ist – die Reststrecke bis
 * dorthin.
 */
data class TrafficEntry(
    val warning: TrafficWarning,
    /** Strecke vom Routenstart bis zur Meldung in Metern. */
    val alongRouteMeters: Double,
    /** Abstand der Meldung zur Route in Metern. */
    val distanceToRouteMeters: Double,
    /** Strecke von der aktuellen Position bis zur Meldung (nie negativ). */
    val distanceAheadMeters: Double,
)

/**
 * Verkehrsmeldungen entlang einer Route, in Fahrtrichtung sortiert.
 *
 * Es werden nur Meldungen beruecksichtigt, die nah an der Route liegen
 * (Standard: 80 m). Liefert die Quelle eine Fahrtrichtung, werden Meldungen
 * der Gegenrichtung verworfen. Mit [position] entfallen bereits deutlich
 * passierte Meldungen; ohne Position wird die gesamte Route betrachtet.
 */
internal fun trafficOnRoute(
    warnings: List<TrafficWarning>,
    routePoints: List<GeoPoint>,
    position: GeoPoint?,
    toleranceMeters: Double = 80.0,
    maxEntries: Int = MAX_TRAFFIC_ENTRIES,
): List<TrafficEntry> {
    if (routePoints.size < 2) return emptyList()

    val positionAlong = position
        ?.let { distanceAndAlongToPolylineMeters(it, routePoints).second }

    return warnings.mapNotNull { warning ->
        val (distance, along) = distanceAndAlongToPolylineMeters(warning.point, routePoints)
        if (distance > toleranceMeters) return@mapNotNull null
        if (oppositeDirection(warning, routePoints)) return@mapNotNull null
        if (positionAlong != null && along < positionAlong - 200.0) return@mapNotNull null

        TrafficEntry(
            warning = warning,
            alongRouteMeters = along,
            distanceToRouteMeters = distance,
            distanceAheadMeters = positionAlong?.let { (along - it).coerceAtLeast(0.0) } ?: along,
        )
    }
        .sortedBy { it.alongRouteMeters }
        .take(maxEntries)
}

/** true, wenn die Meldung laut Quellenrichtung der Gegenrichtung angehoert. */
private fun oppositeDirection(warning: TrafficWarning, routePoints: List<GeoPoint>): Boolean {
    val heading = warning.headingDeg ?: return false
    var bestDistance = Double.MAX_VALUE
    var bestBearing = 0.0
    for (i in 0 until routePoints.size - 1) {
        val a = routePoints[i]
        val b = routePoints[i + 1]
        val distance = distanceToSegmentMeters(warning.point, a, b)
        if (distance < bestDistance) {
            bestDistance = distance
            bestBearing = bearingDegrees(a, b)
        }
    }
    if (bestDistance > 150.0) return false
    val delta = abs(((heading - bestBearing + 540.0) % 360.0) - 180.0)
    return delta > 110.0
}

/** Abstand eines Punktes zu einer Strecke in Metern (ebene Naeherung). */
private fun distanceToSegmentMeters(point: GeoPoint, a: GeoPoint, b: GeoPoint): Double {
    val latRad = Math.toRadians(a.lat)
    val px = (point.lon - a.lon) * cos(latRad)
    val py = point.lat - a.lat
    val bx = (b.lon - a.lon) * cos(latRad)
    val by = b.lat - a.lat
    val lengthSquared = bx * bx + by * by
    val t = if (lengthSquared == 0.0) {
        0.0
    } else {
        ((px * bx + py * by) / lengthSquared).coerceIn(0.0, 1.0)
    }
    val dx = px - t * bx
    val dy = py - t * by
    return sqrt(dx * dx + dy * dy) * 111_320.0
}

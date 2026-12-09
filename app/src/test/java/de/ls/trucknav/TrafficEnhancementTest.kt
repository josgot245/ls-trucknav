package de.ls.trucknav

import de.ls.trucknav.model.GeoPoint
import de.ls.trucknav.model.TrafficKind
import de.ls.trucknav.model.TrafficSource
import de.ls.trucknav.model.TrafficWarning
import de.ls.trucknav.model.TruckPoiKind
import de.ls.trucknav.net.AutobahnService
import de.ls.trucknav.net.TomTomTrafficService
import de.ls.trucknav.net.TrafficBoundingBox
import de.ls.trucknav.ui.mergeTraffic
import de.ls.trucknav.ui.trafficOnRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrafficEnhancementTest {

    @Test
    fun parsesOfficialLorryParking() {
        val body = """
            {
              "parking_lorry": [
                {
                  "identifier": "DE-NW-000047",
                  "title": "A1 | Puttgarden",
                  "subtitle": "Rastplatz Puttgarden",
                  "coordinate": { "lat": 54.5, "long": 11.2 },
                  "description": ["LKW Stellplätze: 30", "PKW Stellplätze: 40"],
                  "lorryParkingFeatureIcons": [
                    { "icon": "toilet", "description": "Toiletten", "style": "blue" },
                    { "icon": "toilet", "description": "Toiletten", "style": "blue" },
                    { "icon": "restaurant", "description": "Gaststätte", "style": "blue" }
                  ]
                }
              ]
            }
        """.trimIndent()

        val pois = AutobahnService.parseParking(body)
        assertNotNull(pois)
        assertEquals(1, pois!!.size)
        val poi = pois.first()
        assertEquals(TruckPoiKind.PARKING_OFFICIAL, poi.kind)
        assertEquals("Rastplatz Puttgarden", poi.name)
        assertEquals("A1 | Puttgarden", poi.address)
        assertEquals(30, poi.capacity)
        assertEquals(listOf("Toiletten", "Gaststätte"), poi.amenities)
        assertEquals(54.5, poi.point.lat, 1e-6)
        assertEquals(11.2, poi.point.lon, 1e-6)
    }

    @Test
    fun skipsParkingWithoutCoordinates() {
        val body = """{"parking_lorry":[{"identifier":"x","title":"A1"}]}"""
        assertEquals(0, AutobahnService.parseParking(body)!!.size)
        assertNull(AutobahnService.parseParking("kein json"))
    }

    @Test
    fun readsLorryCapacity() {
        assertEquals(30, AutobahnService.lorryCapacity(listOf("LKW Stellplätze: 30")))
        assertEquals(12, AutobahnService.lorryCapacity(listOf("LKW-Stellplätze: 12 Plätze")))
        assertNull(AutobahnService.lorryCapacity(listOf("PKW Stellplätze: 40")))
    }

    @Test
    fun officialIdIsStableAndPositive() {
        val first = AutobahnService.stableId("DE-NW-000047")
        val second = AutobahnService.stableId("DE-NW-000047")
        assertEquals(first, second)
        assertTrue(first > 0)
        assertTrue(first != AutobahnService.stableId("DE-NW-000048"))
    }

    @Test
    fun parsesTomTomIncidents() {
        val body = """
            {
              "incidents": [
                {
                  "type": "Feature",
                  "geometry": {
                    "type": "LineString",
                    "coordinates": [[8.12, 50.11], [8.13, 50.12]]
                  },
                  "properties": {
                    "id": "abc123",
                    "iconCategory": 6,
                    "magnitudeOfDelay": 3,
                    "delay": 420,
                    "from": "A5 Ausfahrt 7",
                    "to": "A5 Ausfahrt 8",
                    "roadNumbers": ["A5", "B3"],
                    "events": [
                      { "description": "Stau", "code": 6, "iconCategory": 6 }
                    ]
                  }
                },
                {
                  "type": "Feature",
                  "geometry": { "type": "Point", "coordinates": [8.2, 50.2] },
                  "properties": { "id": "closure1", "iconCategory": 8 }
                }
              ]
            }
        """.trimIndent()

        val warnings = TomTomTrafficService.parse(body)
        assertNotNull(warnings)
        assertEquals(2, warnings!!.size)

        val jam = warnings.first()
        assertEquals("tomtom-abc123", jam.id)
        assertEquals(TrafficSource.TOMTOM, jam.source)
        assertEquals(TrafficKind.TRAFFIC, jam.kind)
        assertTrue(jam.jam)
        assertEquals(7, jam.delayMinutes)
        assertEquals(50.11, jam.point.lat, 1e-6)
        assertEquals(8.12, jam.point.lon, 1e-6)
        assertTrue(jam.subtitle!!.contains("A5"))
        assertNull(jam.headingDeg)

        val closure = warnings.last()
        assertEquals(TrafficKind.CLOSURE, closure.kind)
        assertTrue(closure.blocked)
        assertEquals("Sperrung", closure.title)
    }

    @Test
    fun invalidTomTomBodyReturnsNull() {
        assertNull(TomTomTrafficService.parse("kein json"))
        assertEquals(0, TomTomTrafficService.parse("{}")!!.size)
    }

    @Test
    fun buildsTomTomBoundingBox() {
        val bbox = TrafficBoundingBox(minLat = 50.0, minLon = 8.0, maxLat = 51.0, maxLon = 9.0)
        assertEquals("8.0,50.0,9.0,51.0", TomTomTrafficService.bboxValue(bbox))
    }

    @Test
    fun trafficListIsSortedAlongRouteAndFiltersOffRoute() {
        val route = listOf(
            GeoPoint(50.0, 8.0),
            GeoPoint(50.0, 8.1),
        )
        val warnings = listOf(
            warning("far", 50.5, 8.5),
            warning("late", 50.0, 8.08),
            warning("early", 50.0, 8.02),
        )

        val entries = trafficOnRoute(warnings, route, position = null)
        assertEquals(listOf("early", "late"), entries.map { it.warning.id })
        assertTrue(entries[0].alongRouteMeters < entries[1].alongRouteMeters)
    }

    @Test
    fun trafficListSkipsPassedWarnings() {
        val route = listOf(
            GeoPoint(50.0, 8.0),
            GeoPoint(50.0, 8.1),
        )
        val warnings = listOf(
            warning("behind", 50.0, 8.01),
            warning("ahead", 50.0, 8.09),
        )
        val entries = trafficOnRoute(warnings, route, position = GeoPoint(50.0, 8.05))
        assertEquals(listOf("ahead"), entries.map { it.warning.id })
        assertTrue(entries.first().distanceAheadMeters > 0.0)
    }

    @Test
    fun mergePrefersAutobahnAndSkipsDuplicates() {
        val autobahn = listOf(warning("a", 50.0, 8.0, TrafficSource.AUTOBAHN))
        val tomtom = listOf(
            warning("t-dup", 50.0, 8.0005, TrafficSource.TOMTOM),
            warning("t-new", 50.0, 8.02, TrafficSource.TOMTOM),
        )
        val osm = listOf(warning("o", 50.0, 8.021, TrafficSource.OSM))

        val merged = mergeTraffic(autobahn, tomtom, osm)
        assertEquals(listOf("a", "t-new"), merged.map { it.id })
    }

    private fun warning(
        id: String,
        lat: Double,
        lon: Double,
        source: TrafficSource = TrafficSource.AUTOBAHN,
    ) = TrafficWarning(
        id = id,
        point = GeoPoint(lat, lon),
        title = id,
        subtitle = null,
        kind = TrafficKind.TRAFFIC,
        blocked = false,
        averageSpeedKmh = null,
        delayMinutes = null,
        jam = true,
        source = source,
    )
}

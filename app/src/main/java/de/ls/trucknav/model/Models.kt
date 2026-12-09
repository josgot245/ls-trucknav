package de.ls.trucknav.model

import kotlinx.serialization.Serializable

/** Ein geografischer Punkt in Grad. */
@Serializable
data class GeoPoint(val lat: Double, val lon: Double)

/** Ein Suchtreffer bzw. ein Ziel. Wird auch fuer Favoriten/Verlauf gespeichert. */
@Serializable
data class Place(
    val name: String,
    val subtitle: String,
    val point: GeoPoint,
)

/**
 * Eine einzelne Fahrtspur an der naechsten Verzweigung.
 *
 * [directions] ist eine Bitmaske der moeglichen Fahrtrichtungen (siehe
 * [LaneGuide.Companion]); [active] markiert die Spur, die die Route nimmt.
 */
data class LaneGuide(
    val directions: Int,
    val active: Boolean,
) {
    /** true, wenn die Spur die angegebene Richtung erlaubt. */
    fun has(direction: Int): Boolean = directions and direction != 0

    companion object {
        const val NONE = 1
        const val THROUGH = 2
        const val SHARP_LEFT = 4
        const val LEFT = 8
        const val SLIGHT_LEFT = 16
        const val SLIGHT_RIGHT = 32
        const val RIGHT = 64
        const val SHARP_RIGHT = 128
        const val U_TURN = 256
        const val MERGE_LEFT = 512
        const val MERGE_RIGHT = 1024

        /**
         * Waehlt die fuer die Anzeige wichtigste Richtung, wenn eine Spur
         * mehrere Richtungen erlaubt (z. B. gerade + rechts).
         */
        fun primaryDirection(directions: Int): Int = when {
            directions and U_TURN != 0 -> U_TURN
            directions and SHARP_LEFT != 0 -> SHARP_LEFT
            directions and SHARP_RIGHT != 0 -> SHARP_RIGHT
            directions and LEFT != 0 -> LEFT
            directions and RIGHT != 0 -> RIGHT
            directions and SLIGHT_LEFT != 0 -> SLIGHT_LEFT
            directions and SLIGHT_RIGHT != 0 -> SLIGHT_RIGHT
            directions and MERGE_LEFT != 0 -> MERGE_LEFT
            directions and MERGE_RIGHT != 0 -> MERGE_RIGHT
            directions and THROUGH != 0 -> THROUGH
            else -> NONE
        }
    }
}

/**
 * Strassenklasse einer Kennung nach StVO. Sie bestimmt die Grundfarbe der
 * Beschilderung: Autobahn blau/weiss, Bundes-, Land- und Kreisstrasse
 * gelb/schwarz, Europastrasse gruen/weiss.
 */
enum class RoadClass {
    AUTOBAHN,
    BUNDESSTRASSE,
    LANDSTRASSE,
    KREISSTRASSE,
    EUROPASTRASSE,
    OTHER,
}

/** Eine Strassennummer auf einem Schild (z. B. "A 3") samt ihrer Klasse. */
data class RoadRef(
    val text: String,
    val roadClass: RoadClass,
)

/**
 * Generierte Beschilderung einer Ausfahrt/Verzweigung.
 * Alle Angaben stammen aus OpenStreetMap und ersetzen keine reale Beschilderung.
 */
data class JunctionSign(
    /** Ausfahrtsnummer, z. B. "22". */
    val exitNumber: String?,
    /** Strassennummern der Zielrichtung (eingebettete Logos), z. B. "A 94". */
    val branch: List<RoadRef> = emptyList(),
    /** Zielorte auf dem Schild (Richtung). */
    val toward: List<String>,
    /** Name der Ausfahrt, falls vorhanden. */
    val name: String?,
    /**
     * Klasse der Strasse, auf der man sich beim Manoever befindet. Sie
     * bestimmt die Grundfarbe des Schilds – nicht die Zielstrasse, deren
     * Nummern als eingebettete Logos erscheinen.
     */
    val currentRoad: RoadClass = RoadClass.OTHER,
)

/** Ein Fahranweisungsschritt aus der Route. */
data class Maneuver(
    val index: Int,
    val type: Int,
    val instruction: String,
    val verbal: String,
    val streetNames: List<String>,
    val startDistance: Double,
    val length: Double,
    val time: Double,
    /** Fahrtspuren an der Verzweigung (leer, wenn unbekannt). */
    val lanes: List<LaneGuide> = emptyList(),
    /** Beschilderung der Verzweigung (null, wenn unbekannt). */
    val sign: JunctionSign? = null,
    /**
     * Bei Kreisverkehren die zu nehmende Ausfahrt (1 = erste). Null, wenn
     * unbekannt oder kein Kreisverkehr.
     */
    val roundaboutExit: Int? = null,
)

/** Ein stationaerer Blitzer aus OpenStreetMap. */
data class SpeedCamera(
    val id: Long,
    val point: GeoPoint,
    val maxSpeedKmh: Int?,
    val name: String?,
)

/** Art einer Verkehrsmeldung. */
enum class TrafficKind {
    /** Verkehrsmeldung (Stau, stockender Verkehr, Unfall …). */
    TRAFFIC,

    /** Sperrung. */
    CLOSURE,

    /** Baustelle. */
    ROADWORKS,
}

/** Herkunft einer Verkehrsmeldung (fuer die Quellenangabe in der App). */
enum class TrafficSource {
    /** Autobahn GmbH (verkehr.autobahn.de), nur Bundesautobahnen. */
    AUTOBAHN,

    /** TomTom Traffic (optional mit eigenem API-Key), bundesweit. */
    TOMTOM,

    /** OpenStreetMap (Baustellen abseits der Autobahn, best-effort). */
    OSM,
}

/**
 * Eine Verkehrsmeldung von der Autobahn GmbH (verkehr.autobahn.de) oder –
 * bei gesetztem API-Key – von TomTom. TomTom deckt zusaetzlich Bundes- und
 * Landstrassen ab.
 */
data class TrafficWarning(
    val id: String,
    val point: GeoPoint,
    val title: String,
    val subtitle: String?,
    val kind: TrafficKind,
    val blocked: Boolean,
    val averageSpeedKmh: Int?,
    val delayMinutes: Int?,
    /** true bei Stau/stockendem Verkehr. */
    val jam: Boolean,
    /**
     * Fahrtrichtung des betroffenen Abschnitts in Grad (0 = Nord), falls die
     * Quelle eine Linie liefert. Damit lassen sich Meldungen der
     * Gegenrichtung ausblenden.
     */
    val headingDeg: Double? = null,
    /** Quelle der Meldung. */
    val source: TrafficSource = TrafficSource.AUTOBAHN,
)

/** Art eines LKW-relevanten Punktes. */
enum class TruckPoiKind {
    /** LKW-Parkplatz aus OpenStreetMap. */
    PARKING,

    /** Offizieller LKW-Parkplatz der Autobahn GmbH (mit Kapazitaet). */
    PARKING_OFFICIAL,

    /** Raststaette / Autohof. */
    REST,

    /** Tankstelle (LKW-tauglich). */
    FUEL,

    /** Tankpool24-Station (offizielle Stationsliste). */
    TANKPOOL24,
}

/** Ein LKW-relevanter Punkt (Parkplatz, Raststaette, Tankstelle). */
data class TruckPoi(
    val id: Long,
    val point: GeoPoint,
    val name: String?,
    val kind: TruckPoiKind,
    /** Anschrift bzw. Richtungsangabe (aus der jeweiligen Quelle). */
    val address: String? = null,
    /** LKW-Stellplaetze (nur offizielle Autobahn-Parkplaetze). */
    val capacity: Int? = null,
    /** Ausstattung (nur offizielle Autobahn-Parkplaetze). */
    val amenities: List<String> = emptyList(),
)

/** Eine Durchfahrtshoehen-Beschraenkung aus OpenStreetMap. */
data class HeightRestriction(
    val id: Long,
    val point: GeoPoint,
    /** Zulaessige Durchfahrtshoehe in Metern. */
    val maxHeightM: Double,
    val name: String?,
)

/** Eine berechnete Route inklusive Fahranweisungen. */
data class RouteResult(
    val points: List<GeoPoint>,
    val maneuvers: List<Maneuver>,
    val distance: Double,
    val time: Double,
    val destination: Place?,
    val truckUsed: Boolean,
)

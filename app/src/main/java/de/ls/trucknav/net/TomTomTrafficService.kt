package de.ls.trucknav.net

import android.util.Log
import de.ls.trucknav.model.GeoPoint
import de.ls.trucknav.model.TrafficKind
import de.ls.trucknav.model.TrafficSource
import de.ls.trucknav.model.TrafficWarning
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request

/** Rechteckiger Kartenausschnitt (Grad) fuer die TomTom-Abfrage. */
data class TrafficBoundingBox(
    val minLat: Double,
    val minLon: Double,
    val maxLat: Double,
    val maxLon: Double,
)

/**
 * Verkehrsmeldungen von TomTom Traffic (optional, nur mit eigenem API-Key).
 *
 * Ergaenzt die Autobahn GmbH bundesweit, also auch auf Bundes- und
 * Landstrassen. Die Abfrage beschraenkt sich auf einen Kartenausschnitt
 * (Route bzw. Umkreis) und wird bewusst selten ausgefuehrt, damit das
 * kostenlose Kontingent geschont wird.
 */
class TomTomTrafficService(private val client: OkHttpClient = Http.client) {

    /**
     * @param bbox Kartenausschnitt, in dem Meldungen gesucht werden.
     * @param apiKey TomTom-API-Key.
     * @return Meldungen oder `null`, wenn die Abfrage fehlgeschlagen ist.
     */
    suspend fun incidents(bbox: TrafficBoundingBox, apiKey: String): List<TrafficWarning>? =
        withContext(Dispatchers.IO) {
            val key = apiKey.trim()
            if (key.isEmpty()) return@withContext null
            val base = BASE.toHttpUrlOrNull() ?: return@withContext null
            val url = base.newBuilder()
                .addQueryParameter("key", key)
                .addQueryParameter("bbox", bboxValue(bbox))
                .addQueryParameter("language", "de-DE")
                .addQueryParameter("timeValidityFilter", "present")
                .addQueryParameter("fields", FIELDS)
                .build()
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", Http.USER_AGENT)
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        Log.i(LOG_TAG, "TomTom-Abfrage fehlgeschlagen (HTTP ${response.code})")
                        return@withContext null
                    }
                    val warnings = parse(response.body?.string().orEmpty())
                    Log.i(
                        LOG_TAG,
                        if (warnings == null) "TomTom-Antwort nicht lesbar"
                        else "TomTom: ${warnings.size} Meldungen",
                    )
                    warnings
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.i(LOG_TAG, "TomTom-Abfrage fehlgeschlagen: ${e.message}")
                null
            }
        }

    companion object {
        private const val LOG_TAG = "TruckNavTraffic"
        const val BASE = "https://api.tomtom.com/traffic/services/5/incidentDetails"

        /**
         * Nur die benoetigten Felder anfordern: kleine Antwort und damit
         * weniger Mobilfunkverkehr.
         */
        private const val FIELDS =
            "{incidents{type,geometry{type,coordinates},properties{id,iconCategory," +
                "magnitudeOfDelay,events{description,code,iconCategory},from,to,length," +
                "delay,roadNumbers}}}"

        internal fun bboxValue(bbox: TrafficBoundingBox): String =
            "${bbox.minLon},${bbox.minLat},${bbox.maxLon},${bbox.maxLat}"

        /**
         * Liest die TomTom-Meldungen. Nicht lesbare Eintraege werden
         * uebersprungen; ein syntaktisch unlesbarer Body liefert `null`.
         */
        internal fun parse(body: String): List<TrafficWarning>? {
            val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return null
            val incidents = root["incidents"]?.jsonArray ?: return emptyList()

            return incidents.mapNotNull { element ->
                val obj = element.jsonObject
                val props = obj["properties"]?.jsonObject ?: return@mapNotNull null
                val point = firstPoint(obj["geometry"]?.jsonObject) ?: return@mapNotNull null

                val event = props["events"]?.jsonArray?.firstOrNull()?.jsonObject
                val description = event?.stringOrNull("description")?.trim()?.takeIf { it.isNotBlank() }
                val icon = props.intOrNull("iconCategory")
                    ?: event?.intOrNull("iconCategory")
                    ?: 0
                val kind = when (icon) {
                    8 -> TrafficKind.CLOSURE
                    9 -> TrafficKind.ROADWORKS
                    else -> TrafficKind.TRAFFIC
                }
                val magnitude = props.intOrNull("magnitudeOfDelay") ?: 0
                val delayMinutes = props.intOrNull("delay")
                    ?.let { seconds -> if (seconds >= 60) seconds / 60 else 0 }
                    ?.takeIf { it > 0 }

                val roads = props["roadNumbers"]?.jsonArray
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .orEmpty()
                val from = props.stringOrNull("from")?.trim()?.takeIf { it.isNotBlank() }
                val to = props.stringOrNull("to")?.trim()?.takeIf { it.isNotBlank() }
                val subtitle = listOfNotNull(
                    roads.joinToString(", ").takeIf { it.isNotBlank() },
                    from,
                    to,
                ).joinToString(" · ").ifBlank { null }

                val id = props.stringOrNull("id") ?: buildString {
                    append("ll-")
                    append(((point.lat * 1e5).toLong()))
                    append('-')
                    append(((point.lon * 1e5).toLong()))
                    append('-')
                    append(icon)
                }

                TrafficWarning(
                    id = "tomtom-$id",
                    point = point,
                    title = description ?: categoryLabel(icon),
                    subtitle = subtitle,
                    kind = kind,
                    blocked = icon == 8,
                    averageSpeedKmh = null,
                    delayMinutes = delayMinutes,
                    jam = icon == 6 || magnitude >= 3,
                    headingDeg = null,
                    source = TrafficSource.TOMTOM,
                )
            }
        }

        /** Erster Punkt aus Point, LineString oder MultiLineString. */
        private fun firstPoint(geometry: JsonObject?): GeoPoint? {
            if (geometry == null) return null
            val coordinates = geometry["coordinates"] ?: return null
            val pair = firstCoordinatePair(coordinates) ?: return null
            val lon = pair[0]
            val lat = pair[1]
            if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
            return GeoPoint(lat, lon)
        }

        /** Sucht rekursiv das erste Zahlenpaar [lon, lat] im Geometrie-Array. */
        private fun firstCoordinatePair(element: JsonElement): DoubleArray? {
            val array = element as? JsonArray ?: return null
            if (array.size >= 2) {
                val first = array[0] as? JsonPrimitive
                val second = array[1] as? JsonPrimitive
                if (first != null && second != null) {
                    val lon = first.contentOrNull?.toDoubleOrNull()
                    val lat = second.contentOrNull?.toDoubleOrNull()
                    if (lon != null && lat != null) return doubleArrayOf(lon, lat)
                }
            }
            for (child in array) {
                firstCoordinatePair(child)?.let { return it }
            }
            return null
        }

        /** Kurze deutsche Bezeichnung fuer die TomTom-Kategorie. */
        private fun categoryLabel(icon: Int): String = when (icon) {
            1 -> "Unfall"
            2 -> "Nebel"
            3 -> "Gefährliche Bedingungen"
            4 -> "Regen"
            5 -> "Glätte"
            6 -> "Stau"
            7 -> "Spur gesperrt"
            8 -> "Sperrung"
            9 -> "Baustelle"
            10 -> "Sturm"
            11 -> "Überschwemmung"
            12 -> "Umleitung"
            14 -> "Pannenfahrzeug"
            else -> "Verkehrsmeldung"
        }

        private fun JsonObject.stringOrNull(key: String): String? =
            (this[key] as? JsonPrimitive)?.contentOrNull

        private fun JsonObject.intOrNull(key: String): Int? =
            (this[key] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
    }
}

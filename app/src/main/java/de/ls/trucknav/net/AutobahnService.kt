package de.ls.trucknav.net

import de.ls.trucknav.model.GeoPoint
import de.ls.trucknav.model.TrafficKind
import de.ls.trucknav.model.TrafficWarning
import de.ls.trucknav.model.TruckPoi
import de.ls.trucknav.model.TruckPoiKind
import de.ls.trucknav.util.bearingDegrees
import de.ls.trucknav.util.distanceMeters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Verkehrsmeldungen der Autobahn GmbH fuer eine Bundesautobahn.
 *
 * Quelle: https://verkehr.autobahn.de (offen, kein Schluessel noetig).
 * Geliefert werden Verkehrsmeldungen (inkl. Stau), Sperrungen und Baustellen.
 * Nur Bundesautobahnen – Bundes- und Landstrassen sind nicht enthalten.
 */
class AutobahnService(private val client: OkHttpClient = Http.client) {

    /**
     * @param road Autobahn-Kennung wie "A7" (aus dem Strassennamen).
     * @return Meldungen oder `null`, wenn die Abfrage fehlgeschlagen ist.
     */
    suspend fun warnings(road: String): List<TrafficWarning>? = withContext(Dispatchers.IO) {
        val id = normalizeRoad(road) ?: return@withContext null
        coroutineScope {
            val traffic = async { fetch(id, "warning", TrafficKind.TRAFFIC) }
            val closure = async { fetch(id, "closure", TrafficKind.CLOSURE) }
            val roadworks = async { fetch(id, "roadworks", TrafficKind.ROADWORKS) }
            val parts = listOf(traffic.await(), closure.await(), roadworks.await())
            if (parts.all { it == null }) null else parts.filterNotNull().flatten()
        }
    }

    /**
     * Offizielle LKW-Parkplaetze einer Bundesautobahn inklusive Kapazitaet und
     * Ausstattung.
     *
     * @param road Autobahn-Kennung wie "A7" (aus dem Strassennamen).
     * @return Parkplaetze oder `null`, wenn die Abfrage fehlgeschlagen ist.
     */
    suspend fun parkingLorry(road: String): List<TruckPoi>? = withContext(Dispatchers.IO) {
        val id = normalizeRoad(road) ?: return@withContext null
        val request = Request.Builder()
            .url("$BASE/$id/services/parking_lorry")
            .header("User-Agent", Http.USER_AGENT)
            .build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                parseParking(response.body?.string().orEmpty())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    private fun fetch(road: String, service: String, kind: TrafficKind): List<TrafficWarning>? {
        val request = Request.Builder()
            .url("$BASE/$road/services/$service")
            .header("User-Agent", Http.USER_AGENT)
            .build()
        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                parse(response.body?.string().orEmpty(), kind)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        const val BASE = "https://verkehr.autobahn.de/o/autobahn"

        private val ROAD_IN_NAME = Regex("""A\s?(\d{1,3})""", RegexOption.IGNORE_CASE)

        /** Wandelt einen Strassennamen in eine Autobahn-Kennung ("A7") um. */
        internal fun normalizeRoad(raw: String?): String? {
            val value = raw?.trim()?.replace(" ", "") ?: return null
            val match = ROAD_IN_NAME.find(value) ?: return null
            return "A" + match.groupValues[1]
        }

        internal fun parse(body: String, kind: TrafficKind): List<TrafficWarning>? {
            val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return null
            val key = when (kind) {
                TrafficKind.TRAFFIC -> "warning"
                TrafficKind.CLOSURE -> "closure"
                TrafficKind.ROADWORKS -> "roadworks"
            }
            val array = root[key]?.jsonArray ?: return emptyList()

            return array.mapNotNull { element ->
                val obj = element.jsonObject
                val id = obj.stringOrNull("identifier") ?: return@mapNotNull null
                // Zukunftsdatiertes (noch nicht begonnen) ausblenden.
                if (obj.booleanOrNull("future") == true) return@mapNotNull null
                val coord = obj["coordinate"]?.jsonObject ?: return@mapNotNull null
                val lat = coord.doubleOrNull("lat") ?: return@mapNotNull null
                val lon = coord.doubleOrNull("long") ?: return@mapNotNull null

                val abnormal = obj.stringOrNull("abnormalTrafficType")
                val jam = abnormal != null && (
                    abnormal.contains("QUEUING") ||
                        abnormal.contains("STATIONARY") ||
                        abnormal.contains("SLOW")
                    )

                TrafficWarning(
                    id = id,
                    point = GeoPoint(lat, lon),
                    title = obj.stringOrNull("title") ?: "",
                    subtitle = obj.stringOrNull("subtitle")?.trim()?.takeIf { it.isNotBlank() },
                    kind = kind,
                    blocked = obj.stringOrNull("isBlocked") == "true",
                    averageSpeedKmh = obj.intOrNull("averageSpeed"),
                    delayMinutes = obj.intOrNull("delayTimeValue"),
                    jam = jam,
                    headingDeg = headingOf(obj),
                )
            }
        }

        /**
         * Liest die offiziellen LKW-Parkplaetze aus `parking_lorry`.
         * `description` enthaelt u. a. "LKW Stellplätze: 30"; die
         * `lorryParkingFeatureIcons` liefern die Ausstattung als Klartext.
         */
        internal fun parseParking(body: String): List<TruckPoi>? {
            val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
                ?: return null
            val array = root["parking_lorry"]?.jsonArray ?: return emptyList()

            return array.mapNotNull { element ->
                val obj = element.jsonObject
                val identifier = obj.stringOrNull("identifier") ?: return@mapNotNull null
                val coord = obj["coordinate"]?.jsonObject ?: return@mapNotNull null
                val lat = coord.doubleOrNull("lat") ?: return@mapNotNull null
                val lon = coord.doubleOrNull("long") ?: return@mapNotNull null

                val description = obj["description"]?.jsonArray
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                    .orEmpty()
                val amenities = obj["lorryParkingFeatureIcons"]?.jsonArray
                    ?.mapNotNull { icon ->
                        (icon as? JsonObject)?.stringOrNull("description")?.trim()?.takeIf { it.isNotBlank() }
                    }
                    .orEmpty()
                    .distinct()

                val title = obj.stringOrNull("title")?.trim()?.takeIf { it.isNotBlank() }
                val subtitle = obj.stringOrNull("subtitle")?.trim()?.takeIf { it.isNotBlank() }

                TruckPoi(
                    id = stableId(identifier),
                    point = GeoPoint(lat, lon),
                    name = subtitle ?: title ?: "LKW-Parkplatz",
                    kind = TruckPoiKind.PARKING_OFFICIAL,
                    address = title,
                    capacity = lorryCapacity(description),
                    amenities = amenities,
                )
            }
        }

        /** Liest "LKW Stellplätze: 30" aus der Beschreibungsliste. */
        internal fun lorryCapacity(description: List<String>): Int? =
            description.firstOrNull { it.contains("LKW", ignoreCase = true) }
                ?.substringAfter(':', "")
                ?.trim()
                ?.takeWhile { it.isDigit() }
                ?.toIntOrNull()

        /** Stabile positive 64-Bit-Kennung aus einer Text-ID (FNV-1a). */
        internal fun stableId(text: String): Long {
            var hash = -3750763034362895579L
            for (ch in text) {
                hash = hash xor ch.code.toLong()
                hash *= 1099511628211L
            }
            return hash and Long.MAX_VALUE
        }

        /**
         * Fahrtrichtung des betroffenen Abschnitts aus der GeoJSON-Linie der
         * Meldung. Nur bei ausreichender Laenge, sonst ist die Richtung zu
         * unzuverlaessig.
         */
        private fun headingOf(obj: JsonObject): Double? {            val coords = obj["geometry"]?.jsonObject?.get("coordinates")?.jsonArray ?: return null
            val points = coords.mapNotNull { element ->
                val pair = element as? JsonArray ?: return@mapNotNull null
                val lon = (pair.getOrNull(0) as? JsonPrimitive)
                    ?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
                val lat = (pair.getOrNull(1) as? JsonPrimitive)
                    ?.contentOrNull?.toDoubleOrNull() ?: return@mapNotNull null
                GeoPoint(lat, lon)
            }
            if (points.size < 2) return null
            val from = points.first()
            val to = points.last()
            if (distanceMeters(from, to) < 25.0) return null
            return bearingDegrees(from, to)
        }
    }
}

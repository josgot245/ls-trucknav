package de.ls.trucknav.ui

import android.app.Application
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.ls.trucknav.BuildConfig
import de.ls.trucknav.data.MapStyleMode
import de.ls.trucknav.data.MapStyles
import de.ls.trucknav.data.SettingsRepository
import de.ls.trucknav.data.TruckProfile
import de.ls.trucknav.data.VehicleMode
import de.ls.trucknav.location.LocationFilter
import de.ls.trucknav.location.LocationSmoother
import de.ls.trucknav.location.LocationTracker
import de.ls.trucknav.model.GeoPoint
import de.ls.trucknav.model.HeightRestriction
import de.ls.trucknav.model.Place
import de.ls.trucknav.model.RouteResult
import de.ls.trucknav.model.SpeedCamera
import de.ls.trucknav.model.TrafficKind
import de.ls.trucknav.model.TrafficWarning
import de.ls.trucknav.model.TruckPoi
import de.ls.trucknav.model.TruckPoiKind
import de.ls.trucknav.nav.NavigationEngine
import de.ls.trucknav.net.AutobahnService
import de.ls.trucknav.net.PhotonApi
import de.ls.trucknav.net.RoutingException
import de.ls.trucknav.net.SpeedCameraService
import de.ls.trucknav.net.SpeedLimitService
import de.ls.trucknav.net.Tankpool24Service
import de.ls.trucknav.net.TomTomTrafficService
import de.ls.trucknav.net.TrafficBoundingBox
import de.ls.trucknav.net.TruckInfoService
import de.ls.trucknav.net.UpdateService
import de.ls.trucknav.net.ValhallaApi
import de.ls.trucknav.tts.SpeechPlayer
import de.ls.trucknav.util.ApkInstaller
import de.ls.trucknav.util.DayNight
import de.ls.trucknav.util.Version
import de.ls.trucknav.util.bearingDegrees
import de.ls.trucknav.util.distanceMeters
import de.ls.trucknav.util.distanceToPolylineMeters
import de.ls.trucknav.util.roundedDistance
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.abs

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepo = SettingsRepository(application)
    private val photonApi = PhotonApi()
    private val valhallaApi = ValhallaApi()
    private val speedLimitApi = SpeedLimitService()
    private val cameraApi = SpeedCameraService()
    private val autobahnApi = AutobahnService()
    private val truckInfoApi = TruckInfoService()
    private val tomTomApi = TomTomTrafficService()
    private val tankpoolApi = Tankpool24Service(application.filesDir)
    private val updateApi = UpdateService()
    private val tracker = LocationTracker(application)
    private val locationFilter = LocationFilter()
    private val smoother = LocationSmoother()
    private val speech = SpeechPlayer(application)
    private val engine = NavigationEngine()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var searchJob: Job? = null
    private var routeJob: Job? = null
    private var routeRequestId = 0
    private var pendingRoute = false
    private var lastRecalcAt = 0L
    private var recalcCount = 0
    private var rerouteCapNotified = false

    // Tempolimit: gleitendes Stueck der zuletzt gefahrenen Strecke.
    private var speedLimitJob: Job? = null
    private val recentShape = ArrayList<GeoPoint>()
    private var lastSpeedLookupAt = 0L
    private var lastSpeedLookupPoint: GeoPoint? = null

    // Blitzer: zuletzt abgefragter Mittelpunkt und bereits angesagte IDs.
    private var cameraJob: Job? = null
    private var lastCameraCenter: GeoPoint? = null
    private var lastCameraFetchAt = 0L
    private val announcedCameras = HashSet<Long>()

    // Verkehrsmeldungen (Autobahn GmbH): zuletzt abgefragte Autobahn.
    private var trafficJob: Job? = null
    private var lastTrafficRoad: String? = null
    private var lastTrafficFetchAt = 0L
    private val announcedTraffic = HashSet<String>()

    // Getrennte Puffer der Verkehrsquellen; angezeigt wird die Vereinigung.
    private var autobahnWarnings: List<TrafficWarning> = emptyList()
    private var osmWarnings: List<TrafficWarning> = emptyList()

    // TomTom Traffic (optional, bundesweit): Umkreis und Abfragezeitpunkt.
    private var tomtomJob: Job? = null
    private var tomtomWarnings: List<TrafficWarning> = emptyList()
    private var lastTomtomCenter: GeoPoint? = null
    private var lastTomtomFetchAt = 0L
    private var lastTomtomKey: String? = null

    // Verkehrsliste auf der Route.
    private var trafficListJob: Job? = null
    private var lastTrafficListCenter: GeoPoint? = null

    // Baustellen abseits der Autobahn (OpenStreetMap, best-effort).
    private var roadworksJob: Job? = null
    private var lastRoadworksCenter: GeoPoint? = null
    private var lastRoadworksFetchAt = 0L

    // LKW-Punkte und Durchfahrtshoehen (OpenStreetMap).
    private var poiJob: Job? = null
    private var lastPoiCenter: GeoPoint? = null
    private var lastPoiFetchAt = 0L
    private var overpassPois: List<TruckPoi> = emptyList()

    // Offizielle LKW-Parkplaetze der Autobahn GmbH, je Autobahn zwischengespeichert.
    private val officialParkingByRoad = HashMap<String, List<TruckPoi>>()
    private val officialParkingLoading = HashSet<String>()
    private var officialParkingRoads: Set<String> = emptySet()
    private var officialParkingPois: List<TruckPoi> = emptyList()

    // Tankpool24-Stationen (offizielle Liste, einmalig geladen).
    private var tankpoolJob: Job? = null
    private var tankpoolStations: List<TruckPoi> = emptyList()

    // Liste der Tankpool24-Stationen im Umkreis bzw. entlang der Route.
    private var tankpoolListJob: Job? = null
    private var lastTankpoolListCenter: GeoPoint? = null

    private var heightJob: Job? = null
    private var lastHeightCenter: GeoPoint? = null
    private var lastHeightFetchAt = 0L
    private val announcedHeights = HashSet<Long>()

    init {
        _state.update { it.copy(currentVersion = BuildConfig.VERSION_NAME) }
        viewModelScope.launch {
            val settings = settingsRepo.load()
            speech.setEnabled(settings.voiceEnabled)
            _state.update {
                it.copy(
                    profile = settings.profile,
                    vehicleMode = settings.vehicleMode,
                    routingUrl = settings.routingUrl,
                    tomtomApiKey = settings.tomtomApiKey,
                    carFallback = settings.carFallback,
                    voiceEnabled = settings.voiceEnabled,
                    cameraWarnings = settings.cameraWarnings,
                    trafficEnabled = settings.trafficWarnings,
                    truckPoisEnabled = settings.truckPois,
                    tankpoolPoisEnabled = settings.tankpoolPois,
                    heightWarningsEnabled = settings.heightWarnings,
                    mapStyleMode = settings.mapStyleMode,
                    favorites = settings.favorites,
                    history = settings.history,
                )
            }
            updateMapStyle()
        }
        // Tag/Nacht-Wechsel auch im Stand (ohne GPS-Fix) nachziehen.
        viewModelScope.launch {
            while (true) {
                delay(MAP_STYLE_REFRESH_MS)
                updateMapStyle()
            }
        }
        // Beim Start einmal still nach Updates suchen.
        checkForUpdates(manual = false)
    }

    /** Waehlt den Kartenstil anhand von Modus und aktueller Tageszeit. */
    private fun updateMapStyle() {
        val snapshot = _state.value
        val night = DayNight.isNight(snapshot.location)
        val url = MapStyles.url(snapshot.mapStyleMode, night)
        if (url != snapshot.mapStyleUrl) {
            _state.update { it.copy(mapStyleUrl = url) }
        }
    }

    // ---------------------------------------------------------------- Standort

    fun hasLocationPermission(): Boolean = tracker.hasPermission()

    fun onResume() {
        if (tracker.hasPermission()) {
            _state.update { it.copy(hasPermission = true) }
            startLocationTracking()
        }
    }

    fun onPause() {
        tracker.stop()
    }

    fun onPermissionResult(granted: Boolean) {
        _state.update { it.copy(hasPermission = granted) }
        if (granted) {
            startLocationTracking()
        } else {
            _state.update {
                it.copy(notice = "Ohne Standortberechtigung kann keine Navigation gestartet werden.")
            }
        }
    }

    private fun startLocationTracking() {
        val started = tracker.start { location -> onLocation(location) }
        if (!started) {
            _state.update {
                it.copy(notice = "GPS ist nicht verfügbar. Bitte Standortdienste aktivieren.")
            }
        }
    }

    private fun onLocation(raw: Location) {
        val fix = locationFilter.accept(raw) ?: return

        val timeNanos = if (fix.elapsedRealtimeNanos > 0L) {
            fix.elapsedRealtimeNanos
        } else {
            SystemClock.elapsedRealtimeNanos()
        }
        val rawSpeed = if (fix.hasSpeed()) fix.speed.toDouble() else 0.0
        val rawBearing = if (fix.hasBearing() && rawSpeed > 1.5) fix.bearing else null
        val smoothed = smoother.smooth(
            rawPoint = GeoPoint(fix.latitude, fix.longitude),
            rawBearing = rawBearing,
            rawSpeedMps = rawSpeed,
            timeNanos = timeNanos,
        )

        val current = _state.value
        val navUpdate = if (current.navActive && current.route != null) {
            engine.update(smoothed.point, smoothed.speedMps)
        } else {
            null
        }

        _state.update {
            it.copy(
                location = smoothed.point,
                bearing = smoothed.bearing,
                accuracy = fix.accuracy,
                speedKmh = smoothed.speedMps * 3.6,
                hasPermission = true,
                nav = navUpdate ?: it.nav,
                arrived = navUpdate?.arrived ?: it.arrived,
            )
        }

        navUpdate?.let { update ->
            val announcement = update.announcement
            if (announcement != null) {
                // Fahranweisungen verwerfen aeltere, noch nicht gesprochene
                // Ansagen, damit sie sich nicht aufstauen.
                speech.speak(announcement, flush = true)
            } else if (update.flushSpeech) {
                // Passiertes Manoever: veraltete Ansagen sofort verwerfen.
                speech.stop()
            }
            if (update.offRoute) {
                maybeRecalculate()
            } else {
                onBackOnRoute()
            }
        }

        // Tempolimit und Blitzerwarnung anhand der geglaetteten Position.
        maybeUpdateSpeedLimit(smoothed.point)
        maybeFetchCameras(smoothed.point)

        // Verkehrsmeldungen (Autobahn), LKW-Punkte und Durchfahrtshoehen.
        val routePoints = _state.value.route?.points
        // Sobald eine Route berechnet ist, wird nur noch auf dieser Route
        // gewarnt – unabhaengig davon, ob die Zielfuehrung schon laeuft. Sonst
        // kaemen Warnungen abseits der Route (z. B. zu niedrige Bruecken auf
        // parallel verlaufenden Strassen).
        val restrictToRoute = routePoints != null
        updateCameraWarning(
            point = smoothed.point,
            bearing = smoothed.bearing,
            routePoints = routePoints,
            routeActive = restrictToRoute,
        )
        maybeFetchTraffic(smoothed.point, _state.value.speedLimitRoad)
        updateTrafficWarning(smoothed.point, smoothed.bearing, routePoints, restrictToRoute)
        maybeFetchTruckInfo(smoothed.point)
        updateHeightWarning(smoothed.point, smoothed.bearing, routePoints, restrictToRoute)
        updateMapStyle()

        // Tankpool24-Liste nur bei offenem Fenster und deutlicher Bewegung neu
        // berechnen (die Pruefung gegen die Route ist vergleichsweise teuer).
        if (_state.value.showTankpoolList) {
            val center = lastTankpoolListCenter
            if (center == null || distanceMeters(center, smoothed.point) > TANKPOOL_LIST_REFRESH_DISTANCE_M) {
                refreshTankpoolList()
            }
        }

        // Verkehrsliste ebenso nur bei Bedarf und nach deutlicher Bewegung.
        if (_state.value.showTrafficList) {
            val center = lastTrafficListCenter
            if (center == null || distanceMeters(center, smoothed.point) > TRAFFIC_LIST_REFRESH_DISTANCE_M) {
                refreshTrafficList()
            }
        }

        val updated = _state.value
        if (pendingRoute && updated.destination != null && updated.route == null && !updated.routing) {
            pendingRoute = false
            planRoute()
        }
    }

    // ------------------------------------------------------ Tempolimit/Blitzer

    /** Aktualisiert das Tempolimit, sobald genug neue Strecke vorliegt. */
    private fun maybeUpdateSpeedLimit(point: GeoPoint) {
        val last = recentShape.lastOrNull()
        if (last == null || distanceMeters(last, point) > SHAPE_RESET_DISTANCE_M) {
            recentShape.clear()
        }
        if (recentShape.isEmpty() || distanceMeters(recentShape.last(), point) >= SHAPE_SPACING_M) {
            recentShape.add(point)
            if (recentShape.size > SHAPE_MAX_POINTS) recentShape.removeAt(0)
        }

        if (speedLimitJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastSpeedLookupAt < SPEED_LOOKUP_MIN_INTERVAL_MS) return

        val anchor = lastSpeedLookupPoint
        if (anchor != null && distanceMeters(anchor, point) < SPEED_LOOKUP_DISTANCE_M) return
        if (recentShape.size < 2) return

        val extent = recentShape.zipWithNext { a, b -> distanceMeters(a, b) }.sum()
        if (extent < SHAPE_MIN_EXTENT_M) return

        lastSpeedLookupAt = now
        lastSpeedLookupPoint = point
        val baseUrl = _state.value.routingUrl
        val shape = recentShape.toList()
        speedLimitJob = viewModelScope.launch {
            val info = speedLimitApi.lookup(baseUrl, shape) ?: return@launch
            // LKW-Limit nur im LKW-Modus und ab 3,5 t; im PKW-Modus gilt
            // immer das allgemeine Limit.
            val snapshot = _state.value
            val truck = snapshot.vehicleMode == VehicleMode.TRUCK &&
                snapshot.profile.weight > TRUCK_WEIGHT_THRESHOLD_T
            val limit = if (truck) {
                info.truckSpeedLimitKmh ?: info.speedLimitKmh
            } else {
                info.speedLimitKmh
            }
            _state.update {
                it.copy(
                    speedLimitKmh = limit,
                    speedLimitRoad = info.roadName,
                )
            }
        }
    }

    /** Laedt Blitzer im Umkreis, wenn sich das Fahrzeug weit genug bewegt hat. */
    private fun maybeFetchCameras(point: GeoPoint) {
        if (!_state.value.cameraWarnings) return
        if (cameraJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastCameraFetchAt < CAMERA_MIN_INTERVAL_MS) return
        val center = lastCameraCenter
        if (center != null && distanceMeters(center, point) < CAMERA_REFRESH_DISTANCE_M) return

        lastCameraFetchAt = now
        lastCameraCenter = point
        cameraJob = viewModelScope.launch {
            val cameras = cameraApi.nearby(point)
            if (cameras == null) {
                // Fehlversuch: nach der Mindestpause erneut versuchen.
                lastCameraCenter = null
                return@launch
            }
            _state.update { it.copy(cameras = cameras) }
        }
    }

    /** Bestimmt den naechsten Blitzer vor dem Fahrzeug und warnt einmalig. */
    private fun updateCameraWarning(
        point: GeoPoint,
        bearing: Float,
        routePoints: List<GeoPoint>?,
        routeActive: Boolean,
    ) {
        val snapshot = _state.value
        if (!snapshot.cameraWarnings || snapshot.cameras.isEmpty()) {
            if (snapshot.cameraWarning != null) {
                _state.update { it.copy(cameraWarning = null, cameraWarningDistance = 0.0) }
            }
            return
        }

        var nearest: SpeedCamera? = null
        var nearestDistance = Double.MAX_VALUE

        for (camera in snapshot.cameras) {
            val distance = distanceMeters(point, camera.point)
            if (distance > CAMERA_WARN_DISTANCE_M) continue

            // Nur Blitzer auf der befahrenen Route warnen, sonst droht
            // Fehlalarm von parallel verlaufenden Strassen.
            if (routeActive && routePoints != null &&
                distanceToPolylineMeters(camera.point, routePoints) > CAMERA_ROUTE_TOLERANCE_M
            ) {
                continue
            }

            // Nur warnen, wenn der Blitzer in Fahrtrichtung liegt.
            if (distance > 40.0 && bearingValid(bearing)) {
                val toCamera = bearingDegrees(point, camera.point)
                val delta = abs(((toCamera - bearing + 540.0) % 360.0) - 180.0)
                if (delta > CAMERA_AHEAD_ANGLE_DEG) continue
            }

            if (distance < nearestDistance) {
                nearest = camera
                nearestDistance = distance
            }
        }

        _state.update {
            it.copy(
                cameraWarning = nearest,
                cameraWarningDistance = if (nearest != null) nearestDistance else 0.0,
            )
        }

        if (nearest != null && nearestDistance <= CAMERA_ANNOUNCE_DISTANCE_M &&
            announcedCameras.add(nearest.id)
        ) {
            val limit = nearest.maxSpeedKmh?.let { ", $it Kilometer pro Stunde" }.orEmpty()
            speech.speak("Achtung, Blitzer in ${roundedDistance(nearestDistance)} Metern$limit.")
        }
    }

    private fun bearingValid(bearing: Float): Boolean =
        bearing.isFinite() && bearing >= 0f

    /** Setzt Tempolimit-Kontext zurueck (neue Route / Navigation beendet). */
    private fun resetRoadInfo() {
        speedLimitJob?.cancel()
        recentShape.clear()
        lastSpeedLookupAt = 0L
        lastSpeedLookupPoint = null
        _state.update { it.copy(speedLimitKmh = null, speedLimitRoad = null) }
    }

    /** Setzt Blitzerwarnungen zurueck (neue Route / Navigation beendet). */
    private fun resetCameraWarnings() {
        announcedCameras.clear()
        _state.update { it.copy(cameraWarning = null, cameraWarningDistance = 0.0) }
    }

    // --------------------------------------------- Verkehrsmeldungen (Autobahn)

    /**
     * Laedt Verkehrsmeldungen passend zur befahrenen Strasse. Auf Autobahnen
     * die Meldungen der Autobahn GmbH, sonst (best-effort) Baustellen aus
     * OpenStreetMap, damit auch Landstrassen abgedeckt sind. Ist ein
     * TomTom-Key hinterlegt, kommen bundesweite Meldungen hinzu.
     */
    private fun maybeFetchTraffic(point: GeoPoint, roadName: String?) {
        if (!_state.value.trafficEnabled) {
            clearTraffic()
            return
        }
        val autobahn = AutobahnService.normalizeRoad(roadName)
        if (autobahn != null) {
            maybeFetchAutobahnTraffic(point, autobahn)
        } else {
            maybeFetchOsmRoadworks(point)
        }
        maybeFetchTomTomTraffic(point)
    }

    /** Verwirft alle Verkehrsmeldungen (Quelle gewechselt oder deaktiviert). */
    private fun clearTraffic() {
        trafficJob?.cancel()
        roadworksJob?.cancel()
        tomtomJob?.cancel()
        trafficJob = null
        roadworksJob = null
        tomtomJob = null
        lastTrafficRoad = null
        lastRoadworksCenter = null
        lastTomtomCenter = null
        lastTomtomKey = null
        autobahnWarnings = emptyList()
        osmWarnings = emptyList()
        tomtomWarnings = emptyList()
        publishTraffic(fresh = false)
        _state.update { it.copy(trafficWarning = null, trafficWarningDistance = 0.0) }
    }

    private fun maybeFetchAutobahnTraffic(point: GeoPoint, road: String) {
        // Von der Landstrasse auf die Autobahn gewechselt: OSM-Baustellen weg.
        if (lastRoadworksCenter != null) {
            roadworksJob?.cancel()
            roadworksJob = null
            lastRoadworksCenter = null
            osmWarnings = emptyList()
            publishTraffic(fresh = false)
        }
        if (trafficJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        val roadChanged = road != lastTrafficRoad
        if (!roadChanged && now - lastTrafficFetchAt < TRAFFIC_MIN_INTERVAL_MS) return

        if (roadChanged) {
            // Keine Meldungen der zuvor befahrenen Autobahn weiterzeigen.
            autobahnWarnings = emptyList()
            publishTraffic(fresh = false)
        }
        lastTrafficFetchAt = now
        lastTrafficRoad = road
        trafficJob = viewModelScope.launch {
            val warnings = autobahnApi.warnings(road)
            if (warnings == null) {
                // Fehlversuch: naechster Fix darf es erneut versuchen.
                lastTrafficRoad = null
                return@launch
            }
            autobahnWarnings = warnings
            publishTraffic(fresh = true)
        }
    }

    private fun maybeFetchOsmRoadworks(point: GeoPoint) {
        // Von der Autobahn auf die Landstrasse gewechselt: Meldungen weg.
        if (lastTrafficRoad != null) {
            trafficJob?.cancel()
            trafficJob = null
            lastTrafficRoad = null
            autobahnWarnings = emptyList()
            publishTraffic(fresh = false)
        }
        if (roadworksJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastRoadworksFetchAt < ROADWORKS_MIN_INTERVAL_MS) return
        val center = lastRoadworksCenter
        if (center != null && distanceMeters(center, point) < ROADWORKS_REFRESH_DISTANCE_M) return

        lastRoadworksFetchAt = now
        lastRoadworksCenter = point
        roadworksJob = viewModelScope.launch {
            val warnings = truckInfoApi.roadworks(point)
            if (warnings == null) {
                lastRoadworksCenter = null
                return@launch
            }
            osmWarnings = warnings
            publishTraffic(fresh = true)
        }
    }

    /**
     * Laedt bundesweite Meldungen von TomTom, wenn ein API-Key hinterlegt ist.
     * Die Abfrage laeuft selten (Kontingent) und deckt die Route bzw. einen
     * Umkreis um die Position ab.
     */
    private fun maybeFetchTomTomTraffic(point: GeoPoint) {
        val key = _state.value.tomtomApiKey.trim()
        if (key.isEmpty()) {
            if (tomtomWarnings.isNotEmpty()) {
                tomtomWarnings = emptyList()
                publishTraffic(fresh = false)
            }
            lastTomtomKey = null
            return
        }
        if (tomtomJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        val keyChanged = key != lastTomtomKey
        if (!keyChanged && now - lastTomtomFetchAt < TOMTOM_MIN_INTERVAL_MS) return
        val center = lastTomtomCenter
        if (!keyChanged && center != null &&
            distanceMeters(center, point) < TOMTOM_REFRESH_DISTANCE_M
        ) {
            return
        }

        lastTomtomFetchAt = now
        lastTomtomCenter = point
        lastTomtomKey = key
        val bbox = trafficBoundingBox(point)
        tomtomJob = viewModelScope.launch {
            val warnings = tomTomApi.incidents(bbox, key)
            if (warnings == null) {
                lastTomtomCenter = null
                return@launch
            }
            tomtomWarnings = warnings
            publishTraffic(fresh = true)
        }
    }

    /** Vereinigt die Quellen, aktualisiert den Stand und die offene Liste. */
    private fun publishTraffic(fresh: Boolean) {
        val merged = mergeTraffic(autobahnWarnings, tomtomWarnings, osmWarnings)
        val stamp = if (fresh) System.currentTimeMillis() else null
        _state.update {
            it.copy(
                trafficWarnings = merged,
                trafficFetchedAt = stamp ?: it.trafficFetchedAt,
            )
        }
        refreshTrafficListIfRoute()
    }

    /** Oeffnet das Fenster mit den Verkehrsmeldungen auf der Route. */
    fun openTrafficList() {
        _state.update { it.copy(showTrafficList = true) }
        refreshTrafficList()
    }

    fun closeTrafficList() {
        _state.update { it.copy(showTrafficList = false) }
    }

    /**
     * Berechnet die Meldungen entlang der aktuellen Route in Fahrtrichtung.
     * Laeuft ausserhalb des Haupt-Threads, weil jede Meldung gegen die Route
     * geprueft wird.
     */
    private fun refreshTrafficList() {
        val snapshot = _state.value
        val route = snapshot.route?.points
        if (route == null || route.size < 2) {
            _state.update { it.copy(trafficEntries = emptyList()) }
            return
        }
        val warnings = snapshot.trafficWarnings
        val position = snapshot.location
        trafficListJob?.cancel()
        trafficListJob = viewModelScope.launch {
            val entries = withContext(Dispatchers.Default) {
                trafficOnRoute(warnings, route, position)
            }
            lastTrafficListCenter = position
            _state.update { it.copy(trafficEntries = entries) }
        }
    }

    /**
     * Aktualisiert die Meldungen entlang der Route auch bei geschlossenem
     * Fenster, damit die Anzahl auf der Routenkarte stimmt.
     */
    private fun refreshTrafficListIfRoute() {
        if (_state.value.route != null) refreshTrafficList()
    }

    /**
     * Kartenausschnitt fuer die TomTom-Abfrage: bei vorhandener Route deren
     * Ausdehnung, sonst ein Umkreis um die Position. Sehr lange Routen werden
     * auf einen Bereich um die aktuelle Position begrenzt, damit die Abfrage
     * klein bleibt.
     */
    private fun trafficBoundingBox(point: GeoPoint): TrafficBoundingBox {
        val route = _state.value.route?.points.orEmpty()
        val minLat = route.minOfOrNull { it.lat } ?: point.lat
        val maxLat = route.maxOfOrNull { it.lat } ?: point.lat
        val minLon = route.minOfOrNull { it.lon } ?: point.lon
        val maxLon = route.maxOfOrNull { it.lon } ?: point.lon
        val insideRoute = maxLat - minLat <= TOMTOM_MAX_BBOX_SPAN_DEG &&
            maxLon - minLon <= TOMTOM_MAX_BBOX_SPAN_DEG
        return if (route.size >= 2 && insideRoute) {
            TrafficBoundingBox(
                minLat = minLat - TOMTOM_BBOX_PADDING_DEG,
                minLon = minLon - TOMTOM_BBOX_PADDING_DEG,
                maxLat = maxLat + TOMTOM_BBOX_PADDING_DEG,
                maxLon = maxLon + TOMTOM_BBOX_PADDING_DEG,
            )
        } else {
            TrafficBoundingBox(
                minLat = point.lat - TOMTOM_AREA_RADIUS_DEG,
                minLon = point.lon - TOMTOM_AREA_RADIUS_DEG * 1.6,
                maxLat = point.lat + TOMTOM_AREA_RADIUS_DEG,
                maxLon = point.lon + TOMTOM_AREA_RADIUS_DEG * 1.6,
            )
        }
    }

    /** Bestimmt die naechste relevante Verkehrsmeldung und warnt einmalig. */
    private fun updateTrafficWarning(
        point: GeoPoint,
        bearing: Float,
        routePoints: List<GeoPoint>?,
        routeActive: Boolean,
    ) {
        val snapshot = _state.value
        if (!snapshot.trafficEnabled || snapshot.trafficWarnings.isEmpty()) {
            if (snapshot.trafficWarning != null) {
                _state.update { it.copy(trafficWarning = null, trafficWarningDistance = 0.0) }
            }
            return
        }

        var nearest: TrafficWarning? = null
        var nearestDistance = Double.MAX_VALUE

        for (warning in snapshot.trafficWarnings) {
            val distance = distanceMeters(point, warning.point)
            if (distance > TRAFFIC_WARN_DISTANCE_M) continue
            if (routeActive && routePoints != null &&
                distanceToPolylineMeters(warning.point, routePoints) > TRAFFIC_ROUTE_TOLERANCE_M
            ) {
                continue
            }
            // Meldungen der Gegenrichtung ausblenden, wenn die Quelle die
            // Fahrtrichtung des betroffenen Abschnitts kennt.
            if (bearingValid(bearing) && warning.headingDeg != null) {
                val delta = abs(((warning.headingDeg - bearing + 540.0) % 360.0) - 180.0)
                if (delta > TRAFFIC_OPPOSITE_ANGLE_DEG) continue
            }
            if (distance > 100.0 && bearingValid(bearing)) {
                val toWarning = bearingDegrees(point, warning.point)
                val delta = abs(((toWarning - bearing + 540.0) % 360.0) - 180.0)
                if (delta > TRAFFIC_AHEAD_ANGLE_DEG) continue
            }
            if (distance < nearestDistance) {
                nearest = warning
                nearestDistance = distance
            }
        }

        _state.update {
            it.copy(
                trafficWarning = nearest,
                trafficWarningDistance = if (nearest != null) nearestDistance else 0.0,
            )
        }

        if (nearest != null && nearestDistance <= TRAFFIC_ANNOUNCE_DISTANCE_M &&
            announcedTraffic.add(nearest.id)
        ) {
            val text = when {
                nearest.blocked -> "Achtung, Sperrung in ${roundedDistance(nearestDistance)} Metern."
                nearest.jam -> "Achtung, Stau in ${roundedDistance(nearestDistance)} Metern."
                nearest.kind == TrafficKind.ROADWORKS ->
                    "Achtung, Baustelle in ${roundedDistance(nearestDistance)} Metern."
                else -> "Achtung, Verkehrsmeldung in ${roundedDistance(nearestDistance)} Metern."
            }
            speech.speak(text)
        }
    }

    // ------------------------------------- LKW-Punkte & Durchfahrtshoehen (OSM)

    private fun maybeFetchTruckInfo(point: GeoPoint) {
        val road = AutobahnService.normalizeRoad(_state.value.speedLimitRoad)
        if (road != null) maybeFetchOfficialParking(listOf(road))
        maybeFetchPois(point)
        maybeFetchHeights(point)
    }

    /**
     * Laedt offizielle LKW-Parkplaetze der Autobahn GmbH fuer die angegebenen
     * Autobahnen. Jede Autobahn wird pro Sitzung nur einmal abgefragt.
     */
    private fun maybeFetchOfficialParking(roads: Collection<String>) {
        if (!_state.value.truckPoisEnabled) return
        val wanted = roads
            .mapNotNull { AutobahnService.normalizeRoad(it) }
            .distinct()
            .take(MAX_OFFICIAL_PARKING_ROADS)
        if (wanted.isEmpty()) return
        if (wanted.toSet() != officialParkingRoads) {
            officialParkingRoads = wanted.toSet()
            rebuildOfficialParking()
        }
        for (road in wanted) {
            if (officialParkingByRoad.containsKey(road)) continue
            if (!officialParkingLoading.add(road)) continue
            viewModelScope.launch {
                val pois = autobahnApi.parkingLorry(road)
                officialParkingLoading.remove(road)
                if (pois == null) return@launch
                officialParkingByRoad[road] = pois
                rebuildOfficialParking()
                _state.value.location?.let { publishPois(it) }
            }
        }
    }

    private fun rebuildOfficialParking() {
        officialParkingPois = officialParkingRoads
            .flatMap { officialParkingByRoad[it].orEmpty() }
            .distinctBy { it.id }
    }

    private fun maybeFetchPois(point: GeoPoint) {
        if (!_state.value.truckPoisEnabled) {
            if (_state.value.truckPois.isNotEmpty()) {
                _state.update { it.copy(truckPois = emptyList()) }
            }
            return
        }
        maybeLoadTankpool()
        if (poiJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastPoiFetchAt < POI_MIN_INTERVAL_MS) return
        val center = lastPoiCenter
        if (center != null && distanceMeters(center, point) < POI_REFRESH_DISTANCE_M) return

        lastPoiFetchAt = now
        lastPoiCenter = point
        poiJob = viewModelScope.launch {
            val pois = truckInfoApi.pois(point)
            if (pois == null) {
                lastPoiCenter = null
            } else {
                overpassPois = pois
            }
            publishPois(point)
        }
    }

    /**
     * Laedt die Tankpool24-Liste einmalig und filtert sie danach lokal.
     * [force] laedt die Liste auch dann, wenn die Kartenanzeige der Stationen
     * ausgeschaltet ist (fuer das Listenfenster).
     */
    private fun maybeLoadTankpool(force: Boolean = false) {
        if (!force && !_state.value.tankpoolPoisEnabled) return
        if (tankpoolStations.isNotEmpty() || tankpoolJob?.isActive == true) return
        tankpoolJob = viewModelScope.launch {
            val stations = tankpoolApi.load()
            if (stations == null) {
                _state.update { it.copy(tankpoolLoading = false) }
                return@launch
            }
            tankpoolStations = stations
            if (_state.value.showTankpoolList) refreshTankpoolList()
            _state.value.location?.let { publishPois(it) }
        }
    }

    /** Oeffnet das Fenster mit den Tankpool24-Stationen in der Naehe. */
    fun openTankpoolList() {
        _state.update {
            it.copy(
                showTankpoolList = true,
                tankpoolLoading = tankpoolStations.isEmpty(),
            )
        }
        maybeLoadTankpool(force = true)
        refreshTankpoolList()
    }

    fun closeTankpoolList() {
        _state.update { it.copy(showTankpoolList = false) }
    }

    /**
     * Fuellt die Tankpool24-Liste: ohne aktive Zielfuehrung alle Stationen im
     * Umkreis der Position, mit aktiver Zielfuehrung alle Stationen entlang der
     * Route. Die Berechnung laeuft ausserhalb des Haupt-Threads, weil die
     * Stationen gegen die gesamte Route geprueft werden.
     */
    private fun refreshTankpoolList() {
        val stations = tankpoolStations
        if (stations.isEmpty()) return
        val snapshot = _state.value
        val location = snapshot.location
        val route = if (snapshot.navActive) snapshot.route?.points else null
        tankpoolListJob?.cancel()
        tankpoolListJob = viewModelScope.launch {
            val entries = withContext(Dispatchers.Default) {
                if (!route.isNullOrEmpty()) {
                    tankpoolAlongRoute(stations, route, location, TANKPOOL_ROUTE_RADIUS_M)
                } else if (location != null) {
                    tankpoolNearby(stations, location, TANKPOOL_LIST_RADIUS_M)
                } else {
                    emptyList()
                }
            }
            lastTankpoolListCenter = location
            _state.update { it.copy(tankpoolEntries = entries, tankpoolLoading = false) }
        }
    }

    /** Berechnet die Liste neu, wenn das Fenster gerade offen ist. */
    private fun refreshTankpoolListIfOpen() {
        if (_state.value.showTankpoolList) refreshTankpoolList()
    }

    /** Fuehrt OSM-Punkte, offizielle Parkplaetze und Tankpool24 zur Anzeige zusammen. */
    private fun publishPois(point: GeoPoint) {
        val snapshot = _state.value
        if (!snapshot.truckPoisEnabled) {
            if (snapshot.truckPois.isNotEmpty()) {
                _state.update { it.copy(truckPois = emptyList()) }
            }
            return
        }
        val route = snapshot.route?.points
        val official = officialParkingPois.filter { poi ->
            if (route != null && route.size >= 2) {
                distanceToPolylineMeters(poi.point, route) <= OFFICIAL_PARKING_ROUTE_TOLERANCE_M
            } else {
                distanceMeters(point, poi.point) <= OFFICIAL_PARKING_RADIUS_M
            }
        }
        // Offizielle Parkplaetze haben Vorrang vor angenaeherten OSM-Daten.
        val osm = overpassPois.filter { poi ->
            official.none { distanceMeters(it.point, poi.point) <= OFFICIAL_PARKING_DUPLICATE_M }
        }
        val tankpool = if (snapshot.tankpoolPoisEnabled) {
            tankpoolStations.filter { distanceMeters(point, it.point) <= TANKPOOL_RADIUS_M }
        } else {
            emptyList()
        }
        val merged = (official + osm + tankpool).distinctBy { "${it.kind}:${it.id}" }
        _state.update { it.copy(truckPois = merged) }
    }

    private fun maybeFetchHeights(point: GeoPoint) {
        val snapshot = _state.value
        // Durchfahrtshoehen sind reine LKW-Warnungen und im PKW-Modus sinnlos.
        if (!snapshot.heightWarningsEnabled || snapshot.vehicleMode == VehicleMode.CAR) return
        if (heightJob?.isActive == true) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastHeightFetchAt < HEIGHT_MIN_INTERVAL_MS) return
        val center = lastHeightCenter
        if (center != null && distanceMeters(center, point) < HEIGHT_REFRESH_DISTANCE_M) return

        lastHeightFetchAt = now
        lastHeightCenter = point
        heightJob = viewModelScope.launch {
            val restrictions = truckInfoApi.heightRestrictions(point)
            if (restrictions == null) {
                lastHeightCenter = null
                return@launch
            }
            _state.update { it.copy(heightRestrictions = restrictions) }
        }
    }

    /** Warnt vor Bruecken/Unterfuehrungen, die niedriger als das Fahrzeug sind. */
    private fun updateHeightWarning(
        point: GeoPoint,
        bearing: Float,
        routePoints: List<GeoPoint>?,
        routeActive: Boolean,
    ) {
        val snapshot = _state.value
        if (!snapshot.heightWarningsEnabled || snapshot.vehicleMode == VehicleMode.CAR) {
            if (snapshot.heightWarning != null) {
                _state.update { it.copy(heightWarning = null, heightWarningDistance = 0.0) }
            }
            return
        }

        val vehicleHeight = snapshot.profile.height
        var nearest: HeightRestriction? = null
        var nearestDistance = Double.MAX_VALUE

        for (restriction in snapshot.heightRestrictions) {
            // Passt das Fahrzeug durch, ist die Beschraenkung irrelevant.
            if (restriction.maxHeightM >= vehicleHeight) continue
            val distance = distanceMeters(point, restriction.point)
            if (distance > HEIGHT_WARN_DISTANCE_M) continue
            if (routeActive && routePoints != null &&
                distanceToPolylineMeters(restriction.point, routePoints) > HEIGHT_ROUTE_TOLERANCE_M
            ) {
                continue
            }
            if (distance > 60.0 && bearingValid(bearing)) {
                val toRestriction = bearingDegrees(point, restriction.point)
                val delta = abs(((toRestriction - bearing + 540.0) % 360.0) - 180.0)
                if (delta > HEIGHT_AHEAD_ANGLE_DEG) continue
            }
            if (distance < nearestDistance) {
                nearest = restriction
                nearestDistance = distance
            }
        }

        _state.update {
            it.copy(
                heightWarning = nearest,
                heightWarningDistance = if (nearest != null) nearestDistance else 0.0,
            )
        }

        if (nearest != null && nearestDistance <= HEIGHT_ANNOUNCE_DISTANCE_M &&
            announcedHeights.add(nearest.id)
        ) {
            val height = String.format(java.util.Locale.GERMANY, "%.2f", nearest.maxHeightM)
            speech.speak(
                "Achtung, Durchfahrtshöhe $height Meter in ${roundedDistance(nearestDistance)} Metern.",
            )
        }
    }

    /** Setzt Verkehrs-, POI- und Hoehenwarnungen zurueck (neue Route). */
    private fun resetTruckInfo() {
        announcedTraffic.clear()
        announcedHeights.clear()
        lastTrafficRoad = null
        lastRoadworksCenter = null
        autobahnWarnings = emptyList()
        osmWarnings = emptyList()
        tomtomWarnings = emptyList()
        lastTomtomCenter = null
        lastTomtomKey = null
        officialParkingRoads = emptySet()
        officialParkingPois = emptyList()
        trafficListJob?.cancel()
        _state.update {
            it.copy(
                trafficWarning = null,
                trafficWarningDistance = 0.0,
                trafficWarnings = emptyList(),
                trafficEntries = emptyList(),
                trafficFetchedAt = null,
                showTrafficList = false,
                heightWarning = null,
                heightWarningDistance = 0.0,
            )
        }
    }

    // ------------------------------------------------------------------ Suche

    fun openSearch() {
        _state.update { it.copy(showSearch = true) }
    }

    fun closeSearch() {
        _state.update { it.copy(showSearch = false) }
    }

    fun onQueryChange(query: String) {
        _state.update { it.copy(query = query) }
        searchJob?.cancel()
        if (query.trim().length < 3) {
            _state.update { it.copy(results = emptyList(), searching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            delay(400)
            _state.update { it.copy(searching = true) }
            try {
                val results = photonApi.search(query.trim(), _state.value.location)
                    .distinctBy { "${it.name}|${it.point.lat}|${it.point.lon}" }
                _state.update { it.copy(results = results, searching = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(searching = false, routeError = "Suche fehlgeschlagen: ${e.message}")
                }
            }
        }
    }

    fun selectDestination(place: Place) {
        routeJob?.cancel()
        routeRequestId++
        engine.clear()
        speech.stop()
        recalcCount = 0
        rerouteCapNotified = false
        pendingRoute = false
        resetRoadInfo()
        resetCameraWarnings()
        resetTruckInfo()
        _state.update {
            it.copy(
                destination = place,
                query = place.name,
                results = emptyList(),
                searching = false,
                showSearch = false,
                showTankpoolList = false,
                route = null,
                routeOptions = emptyList(),
                selectedRouteIndex = 0,
                routeError = null,
                navActive = false,
                nav = null,
                arrived = false,
                notice = null,
                selectedPoi = null,
            )
        }
        if (_state.value.location == null) {
            pendingRoute = true
            _state.update { it.copy(notice = "GPS-Signal wird gesucht …") }
        } else {
            planRoute()
        }
    }

    // ------------------------------------------------------- Favoriten/Verlauf

    /** Fuegt ein Ziel zu den Favoriten hinzu bzw. entfernt es wieder. */
    fun toggleFavorite(place: Place) {
        val current = _state.value.favorites
        val updated = if (current.any { it == place }) {
            current.filterNot { it == place }
        } else {
            listOf(place) + current
        }
        _state.update { it.copy(favorites = updated) }
        viewModelScope.launch { settingsRepo.saveFavorites(updated) }
    }

    /** Loescht den Verlauf der zuletzt gestarteten Ziele. */
    fun clearHistory() {
        if (_state.value.history.isEmpty()) return
        _state.update { it.copy(history = emptyList()) }
        viewModelScope.launch { settingsRepo.saveHistory(emptyList()) }
    }

    /** Merkt sich ein gestartetes Ziel im Verlauf (neueste zuerst). */
    private fun recordHistory(place: Place) {
        val updated = (listOf(place) + _state.value.history.filterNot { it == place })
            .take(HISTORY_MAX)
        _state.update { it.copy(history = updated) }
        viewModelScope.launch { settingsRepo.saveHistory(updated) }
    }

    // ------------------------------------------------------------------ Route

    /**
     * Startet eine Routenberechnung. Eine eventuell laufende Anfrage wird
     * abgebrochen; [routeRequestId] stellt sicher, dass nur die jeweils
     * letzte Anfrage das Ergebnis uebernehmen darf und dass `routing` auch
     * nach einem Abbruch zuverlaessig zurueckgesetzt wird.
     */
    fun planRoute() {
        val snapshot = _state.value
        val destination = snapshot.destination ?: return
        val start = snapshot.location
        if (start == null) {
            pendingRoute = true
            _state.update { it.copy(notice = "GPS-Signal wird gesucht …") }
            return
        }

        routeJob?.cancel()
        val token = ++routeRequestId
        val truck = snapshot.vehicleMode == VehicleMode.TRUCK
        routeJob = viewModelScope.launch {
            _state.update { it.copy(routing = true, routeError = null) }
            try {
                val routes = valhallaApi.route(
                    from = start,
                    to = destination.point,
                    profile = snapshot.profile,
                    truck = truck,
                    baseUrl = snapshot.routingUrl,
                )
                if (token != routeRequestId) return@launch
                applyRoute(routes.map { it.copy(destination = destination) }, 0)
            } catch (e: CancellationException) {
                throw e
            } catch (truckError: Exception) {
                if (token != routeRequestId) return@launch
                // Im PKW-Modus ist bereits mit PKW-Profil geroutet worden;
                // ein Ausweichversuch auf die PKW-Route ergibt dann keinen Sinn.
                if (truck && snapshot.carFallback) {
                    fallbackToCar(token, start, destination, snapshot, truckError)
                } else {
                    reportRouteFailure(token, truckError)
                }
            } finally {
                if (token == routeRequestId) {
                    _state.update { it.copy(routing = false) }
                }
            }
        }
    }

    private suspend fun fallbackToCar(
        token: Int,
        start: GeoPoint,
        destination: Place,
        snapshot: UiState,
        truckError: Exception,
    ) {
        try {
            val carRoutes = valhallaApi.route(
                from = start,
                to = destination.point,
                profile = snapshot.profile,
                truck = false,
                baseUrl = snapshot.routingUrl,
            )
            if (token != routeRequestId) return
            applyRoute(carRoutes.map { it.copy(destination = destination) }, 0)
            _state.update {
                it.copy(
                    notice = "Keine LKW-Route gefunden – PKW-Route aktiv. Beschilderung beachten!",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (carError: Exception) {
            // Die LKW-Fehlermeldung ist fuer den Fahrer die relevantere.
            reportRouteFailure(token, truckError)
        }
    }

    /**
     * Fehler sichtbar machen: waehrend der Navigation gibt es keine
     * Fehlerkarte, deshalb zusaetzlich eine Snackbar-Meldung.
     */
    private fun reportRouteFailure(token: Int, error: Exception) {
        if (token != routeRequestId) return
        val message = friendlyError(error)
        _state.update {
            it.copy(
                routeError = message,
                notice = if (it.navActive) {
                    "Neuberechnung fehlgeschlagen: $message"
                } else {
                    it.notice
                },
            )
        }
    }

    /**
     * Uebernimmt eine oder mehrere berechnete Routen. [index] waehlt die
     * aktive Route; die uebrigen bleiben als Ausweichrouten zum Vergleich.
     */
    private fun applyRoute(options: List<RouteResult>, index: Int) {
        if (options.isEmpty()) return
        val route = options[index.coerceIn(options.indices)]
        engine.setRoute(route)
        recalcCount = 0
        rerouteCapNotified = false
        resetRoadInfo()
        resetCameraWarnings()
        resetTruckInfo()
        _state.update {
            it.copy(
                route = route,
                routeOptions = options,
                selectedRouteIndex = index.coerceIn(options.indices),
                routing = false,
                routeError = null,
                nav = if (it.navActive) engine.initialUpdate() else it.nav,
            )
        }
        maybeFetchOfficialParking(autobahnRoadsIn(route))
        _state.value.location?.let { publishPois(it) }
        refreshTankpoolListIfOpen()
        // Nach dem Zuruecksetzen sofort neue Verkehrsdaten fuer die Route holen,
        // damit Routenkarte und Liste nicht leer bleiben.
        lastTomtomFetchAt = 0L
        lastTomtomCenter = null
        _state.value.location?.let { point ->
            maybeFetchTraffic(point, _state.value.speedLimitRoad)
        }
        refreshTrafficListIfRoute()
    }

    /** Waehlt eine der vorgeschlagenen Routen aus (Tippen in der Vorschau). */
    fun selectRoute(index: Int) {
        val snapshot = _state.value
        val options = snapshot.routeOptions
        if (index !in options.indices || index == snapshot.selectedRouteIndex) return
        applyRoute(options, index)
    }

    /**
     * Oeffnet die Info-Karte eines angetippten LKW-Punktes bzw. schliesst sie
     * wieder, wenn ins Leere getippt wurde.
     */
    fun selectPoi(poi: TruckPoi?) {
        if (_state.value.selectedPoi == poi) return
        _state.update { it.copy(selectedPoi = poi) }
    }

    /** Plant eine Route zur angetippten Station und schliesst die Info-Karte. */
    fun routeToPoi(poi: TruckPoi) {
        val name = poi.name ?: "Tankpool24-Station"
        val subtitle = poi.address ?: "Tankpool24"
        selectDestination(Place(name = name, subtitle = subtitle, point = poi.point))
    }

    fun retryRoute() {
        _state.update { it.copy(routeError = null) }
        planRoute()
    }

    fun clearDestination() {
        routeJob?.cancel()
        routeRequestId++
        engine.clear()
        speech.stop()
        pendingRoute = false
        recalcCount = 0
        lastRecalcAt = 0L
        rerouteCapNotified = false
        resetRoadInfo()
        resetCameraWarnings()
        resetTruckInfo()
        _state.update {
            it.copy(
                destination = null,
                route = null,
                routeOptions = emptyList(),
                selectedRouteIndex = 0,
                query = "",
                results = emptyList(),
                routeError = null,
                navActive = false,
                nav = null,
                arrived = false,
                routing = false,
                selectedPoi = null,
            )
        }
        refreshTankpoolListIfOpen()
    }

    private fun maybeRecalculate() {
        val snapshot = _state.value
        if (!snapshot.navActive || snapshot.routing) return

        val now = SystemClock.elapsedRealtime()
        if (now - lastRecalcAt < REROUTE_COOLDOWN_MS) return
        if (recalcCount >= MAX_REROUTES) {
            if (!rerouteCapNotified) {
                rerouteCapNotified = true
                _state.update {
                    it.copy(
                        notice = "Route verlassen, Neuberechnung mehrfach fehlgeschlagen. " +
                            "Bitte Navigation neu starten.",
                    )
                }
            }
            return
        }

        lastRecalcAt = now
        recalcCount++
        planRoute()
    }

    /** Zurueck auf der Route: Zaehler freigeben, damit spaeter wieder
     *  automatisch neu berechnet werden kann. */
    private fun onBackOnRoute() {
        if (recalcCount != 0 || rerouteCapNotified) {
            recalcCount = 0
            rerouteCapNotified = false
        }
    }

    // ------------------------------------------------------------- Navigation

    fun startNavigation() {
        val route = _state.value.route ?: return
        engine.setRoute(route)
        recalcCount = 0
        lastRecalcAt = 0L
        rerouteCapNotified = false
        resetRoadInfo()
        resetCameraWarnings()
        resetTruckInfo()
        val initial = engine.initialUpdate()
        _state.update {
            it.copy(
                navActive = true,
                arrived = false,
                nav = initial,
                showSearch = false,
                // Nach dem Start der Zielfuehrung werden die nicht gewaehlten
                // Routenvorschlaege nicht mehr angezeigt (weder als Liste noch
                // als Linie auf der Karte).
                routeOptions = emptyList(),
                selectedRouteIndex = 0,
            )
        }
        refreshTankpoolListIfOpen()
        (route.destination ?: _state.value.destination)?.let { recordHistory(it) }
    }

    fun stopNavigation() {
        engine.clear()
        speech.stop()
        recalcCount = 0
        lastRecalcAt = 0L
        rerouteCapNotified = false
        resetRoadInfo()
        resetCameraWarnings()
        resetTruckInfo()
        _state.update {
            it.copy(navActive = false, nav = null, arrived = false)
        }
        maybeFetchOfficialParking(autobahnRoadsIn(_state.value.route))
        _state.value.location?.let { publishPois(it) }
        refreshTankpoolListIfOpen()
    }

    fun toggleVoice() {
        val enabled = !_state.value.voiceEnabled
        speech.setEnabled(enabled)
        if (!enabled) speech.stop()
        _state.update { it.copy(voiceEnabled = enabled) }
        viewModelScope.launch { settingsRepo.saveVoiceEnabled(enabled) }
    }

    // ------------------------------------------------------------- Einstellung

    fun openSettings() {
        _state.update { it.copy(showSettings = true) }
    }

    fun closeSettings() {
        _state.update { it.copy(showSettings = false) }
    }

    fun saveProfile(profile: TruckProfile) {
        val safe = profile.sanitized()
        _state.update { it.copy(profile = safe) }
        viewModelScope.launch { settingsRepo.saveProfile(safe) }
        if (_state.value.route != null) {
            planRoute()
        }
    }

    fun saveAppSettings(
        routingUrl: String,
        tomtomApiKey: String,
        vehicleMode: VehicleMode,
        carFallback: Boolean,
        cameraWarnings: Boolean,
        trafficWarnings: Boolean,
        truckPois: Boolean,
        tankpoolPois: Boolean,
        heightWarnings: Boolean,
        mapStyleMode: MapStyleMode,
    ) {
        val cleanUrl = routingUrl.trim().ifBlank { SettingsRepository.DEFAULT_ROUTING_URL }
        val cleanKey = tomtomApiKey.trim()
        val wasCamera = _state.value.cameraWarnings
        val wasTraffic = _state.value.trafficEnabled
        val wasPois = _state.value.truckPoisEnabled
        val wasTankpool = _state.value.tankpoolPoisEnabled
        val wasHeights = _state.value.heightWarningsEnabled
        val wasMode = _state.value.vehicleMode
        val wasTomTomKey = _state.value.tomtomApiKey
        _state.update {
            it.copy(
                routingUrl = cleanUrl,
                tomtomApiKey = cleanKey,
                vehicleMode = vehicleMode,
                carFallback = carFallback,
                cameraWarnings = cameraWarnings,
                trafficEnabled = trafficWarnings,
                truckPoisEnabled = truckPois,
                tankpoolPoisEnabled = tankpoolPois,
                heightWarningsEnabled = heightWarnings,
                mapStyleMode = mapStyleMode,
            )
        }
        updateMapStyle()
        viewModelScope.launch {
            settingsRepo.saveRoutingUrl(cleanUrl)
            settingsRepo.saveTomTomApiKey(cleanKey)
            settingsRepo.saveVehicleMode(vehicleMode)
            settingsRepo.saveCarFallback(carFallback)
            settingsRepo.saveCameraWarnings(cameraWarnings)
            settingsRepo.saveTrafficWarnings(trafficWarnings)
            settingsRepo.saveTruckPois(truckPois)
            settingsRepo.saveTankpoolPois(tankpoolPois)
            settingsRepo.saveHeightWarnings(heightWarnings)
            settingsRepo.saveMapStyleMode(mapStyleMode)
        }
        if (cleanKey.isEmpty()) {
            if (tomtomWarnings.isNotEmpty() || wasTomTomKey.isNotEmpty()) {
                tomtomWarnings = emptyList()
                publishTraffic(fresh = false)
            }
            lastTomtomFetchAt = 0L
            lastTomtomCenter = null
            lastTomtomKey = null
        } else {
            // Beim Speichern neu abfragen, damit ein neuer Key sofort wirkt
            // und die Liste den aktuellen Stand zeigt.
            lastTomtomFetchAt = 0L
            lastTomtomCenter = null
            _state.value.location?.let { maybeFetchTomTomTraffic(it) }
        }
        when {
            !cameraWarnings -> _state.update {
                it.copy(cameras = emptyList(), cameraWarning = null, cameraWarningDistance = 0.0)
            }

            !wasCamera -> {
                // Gerade aktiviert: Bestand neu laden.
                lastCameraCenter = null
                lastCameraFetchAt = 0L
                _state.update { it.copy(cameraWarning = null, cameraWarningDistance = 0.0) }
            }
        }
        when {
            !trafficWarnings -> clearTraffic()

            !wasTraffic -> {
                lastTrafficRoad = null
                lastRoadworksCenter = null
                lastTrafficFetchAt = 0L
                lastRoadworksFetchAt = 0L
                lastTomtomCenter = null
                lastTomtomFetchAt = 0L
                lastTomtomKey = null
            }
        }
        when {
            !truckPois -> {
                officialParkingRoads = emptySet()
                officialParkingPois = emptyList()
                _state.update { it.copy(truckPois = emptyList()) }
            }

            !wasPois || tankpoolPois != wasTankpool -> {
                lastPoiCenter = null
                lastPoiFetchAt = 0L
                maybeFetchOfficialParking(autobahnRoadsIn(_state.value.route))
                _state.value.location?.let { publishPois(it) }
            }
        }
        when {
            !heightWarnings -> _state.update {
                it.copy(
                    heightRestrictions = emptyList(),
                    heightWarning = null,
                    heightWarningDistance = 0.0,
                )
            }

            !wasHeights -> {
                lastHeightCenter = null
                lastHeightFetchAt = 0L
            }
        }
        // Im PKW-Modus sind Durchfahrtshoehen-Warnungen sinnlos.
        if (vehicleMode == VehicleMode.CAR && _state.value.heightRestrictions.isNotEmpty()) {
            _state.update {
                it.copy(
                    heightRestrictions = emptyList(),
                    heightWarning = null,
                    heightWarningDistance = 0.0,
                )
            }
        }
        // Modus gewechselt: bestehende Route mit dem neuen Profil neu berechnen.
        if (vehicleMode != wasMode && _state.value.route != null) {
            planRoute()
        }
    }

    /** Wechselt zwischen LKW- und PKW-Modus (Kurzwahl in der Kopfzeile). */
    fun setVehicleMode(mode: VehicleMode) {
        val snapshot = _state.value
        if (snapshot.vehicleMode == mode) return
        _state.update {
            it.copy(
                vehicleMode = mode,
                notice = if (mode == VehicleMode.CAR) "PKW-Modus aktiv" else "LKW-Modus aktiv",
                heightRestrictions = emptyList(),
                heightWarning = null,
                heightWarningDistance = 0.0,
            )
        }
        viewModelScope.launch { settingsRepo.saveVehicleMode(mode) }
        if (_state.value.route != null) {
            planRoute()
        }
    }

    /** Schaltet den Fahrzeugmodus um (Kurzwahl in der Kopfzeile). */
    fun toggleVehicleMode() {
        setVehicleMode(
            if (_state.value.vehicleMode == VehicleMode.TRUCK) {
                VehicleMode.CAR
            } else {
                VehicleMode.TRUCK
            },
        )
    }

    // ------------------------------------------------------------------ Update

    /**
     * Prueft GitHub auf eine neuere Version. [manual] steuert, ob auch bei
     * "kein Update"/Fehler eine Rueckmeldung erfolgt.
     */
    fun checkForUpdates(manual: Boolean = false) {
        if (_state.value.updateChecking) return
        _state.update { it.copy(updateChecking = true, updateError = null, updateMessage = null) }
        viewModelScope.launch {
            val info = updateApi.latest()
            if (info == null) {
                _state.update {
                    it.copy(
                        updateChecking = false,
                        updateError = if (manual) {
                            "Update-Prüfung fehlgeschlagen. Internetverbindung prüfen."
                        } else {
                            null
                        },
                    )
                }
                return@launch
            }
            val current = _state.value.currentVersion
            if (Version.isNewer(info.version, current)) {
                _state.update {
                    it.copy(
                        updateChecking = false,
                        updateInfo = info,
                        updateError = null,
                        updateMessage = null,
                        // Waehrend der Navigation nicht ungefragt einblenden.
                        showUpdateDialog = manual || !it.navActive,
                    )
                }
            } else {
                _state.update {
                    it.copy(
                        updateChecking = false,
                        updateInfo = null,
                        updateMessage = if (manual) "Die App ist aktuell (Version $current)." else null,
                    )
                }
            }
        }
    }

    fun dismissUpdateDialog() {
        _state.update { it.copy(showUpdateDialog = false) }
    }

    /** Laedt die neue APK herunter und startet die Installation. */
    fun installUpdate() {
        if (_state.value.updateDownloading) return
        val info = _state.value.updateInfo ?: return
        val app = getApplication<Application>()

        // Fehlt die Berechtigung "Unbekannte Apps", zuerst dorthin fuehren.
        if (!ApkInstaller.canInstall(app)) {
            ApkInstaller.requestInstallPermission(app)
            _state.update {
                it.copy(
                    updateError = null,
                    updateMessage = "\"Unbekannte Apps installieren\" für LS TruckNav erlauben " +
                        "und danach erneut auf Aktualisieren tippen.",
                )
            }
            return
        }

        val url = info.downloadUrl
        if (url == null) {
            // Kein APK-Asset vorhanden: Release-Seite im Browser oeffnen.
            openUpdatePage(info.pageUrl)
            return
        }
        _state.update {
            it.copy(
                updateDownloading = true,
                updateProgress = 0f,
                updateError = null,
                updateMessage = null,
            )
        }
        viewModelScope.launch {
            val file = updateApi.download(url, app) { progress ->
                _state.update { it.copy(updateProgress = progress) }
            }
            if (file == null) {
                _state.update {
                    it.copy(
                        updateDownloading = false,
                        updateProgress = null,
                        updateError = "Download fehlgeschlagen. Bitte erneut versuchen.",
                    )
                }
                return@launch
            }
            _state.update { it.copy(updateDownloading = false, updateProgress = null) }
            ApkInstaller.install(app, file)
        }
    }

    private fun openUpdatePage(url: String) {
        if (url.isBlank()) return
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            getApplication<Application>().startActivity(intent)
        }
    }

    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    fun clearError() {
        _state.update { it.copy(routeError = null) }
    }

    private fun friendlyError(error: Exception): String = when (error) {
        is RoutingException -> error.message ?: "Route konnte nicht berechnet werden."
        is IOException -> "Keine Verbindung zum Routing-Server. Internet prüfen."
        else -> error.message?.takeIf { it.isNotBlank() }
            ?: "Route konnte nicht berechnet werden."
    }

    override fun onCleared() {
        tracker.stop()
        speech.shutdown()
        super.onCleared()
    }

    private companion object {
        /** Autobahnen, die in den Manoevern einer Route vorkommen. */
        internal fun autobahnRoadsIn(route: RouteResult?): List<String> {
            if (route == null) return emptyList()
            val texts = route.maneuvers.flatMap { maneuver ->
                maneuver.streetNames + maneuver.sign?.branch?.map { it.text }.orEmpty()
            }
            return texts.mapNotNull { AutobahnService.normalizeRoad(it) }.distinct()
        }

        /** Tag/Nacht-Kartenstil regelmaessig neu pruefen (auch im Stand). */
        const val MAP_STYLE_REFRESH_MS = 5 * 60_000L

        /** Ab diesem Gewicht gelten die LKW-Tempolimits (§ 3 StVO). */
        const val TRUCK_WEIGHT_THRESHOLD_T = 3.5

        /** Mindestabstand zwischen zwei automatischen Neuberechnungen. */
        const val REROUTE_COOLDOWN_MS = 8_000L

        /** Obergrenze pro Routenabschnitt; wird auf der Route zurueckgesetzt. */
        const val MAX_REROUTES = 10

        /** Anzahl der im Verlauf gemerkten Ziele. */
        const val HISTORY_MAX = 8

        /** Punkte im gleitenden Streckenstueck fuer das Tempolimit. */
        const val SHAPE_MAX_POINTS = 12

        /** Mindestabstand zweier Punkte im Streckenstueck. */
        const val SHAPE_SPACING_M = 10.0

        /** Mindestlaenge des Streckenstuecks fuer ein Map-Matching. */
        const val SHAPE_MIN_EXTENT_M = 35.0

        /** Groesserer Sprung -> altes Streckenstueck verwerfen. */
        const val SHAPE_RESET_DISTANCE_M = 250.0

        /** Tempolimit fruehestens nach dieser Zeit erneut abfragen. */
        const val SPEED_LOOKUP_MIN_INTERVAL_MS = 12_000L

        /** Tempolimit erst nach dieser Strecke erneut abfragen. */
        const val SPEED_LOOKUP_DISTANCE_M = 120.0

        /** Blitzer im Umkreis dieses Radius laden. */
        const val CAMERA_REFRESH_DISTANCE_M = 4_000.0

        /** Mindestpause zwischen zwei Blitzer-Abfragen. */
        const val CAMERA_MIN_INTERVAL_MS = 60_000L

        /** Warnabstand vor einem Blitzer. */
        const val CAMERA_WARN_DISTANCE_M = 700.0

        /** Ab diesem Abstand wird der Blitzer einmal angesagt. */
        const val CAMERA_ANNOUNCE_DISTANCE_M = 450.0

        /** Maximaler Abstand des Blitzers zur Route. */
        const val CAMERA_ROUTE_TOLERANCE_M = 40.0

        /** Oeffnungswinkel des Warnkegels in Fahrtrichtung. */
        const val CAMERA_AHEAD_ANGLE_DEG = 75.0

        /** Mindestpause zwischen zwei Verkehrsmeldungs-Abfragen. */
        const val TRAFFIC_MIN_INTERVAL_MS = 120_000L

        /** Warnabstand vor einer Verkehrsmeldung. */
        const val TRAFFIC_WARN_DISTANCE_M = 5_000.0

        /** Ab diesem Abstand wird die Meldung einmal angesagt. */
        const val TRAFFIC_ANNOUNCE_DISTANCE_M = 1_000.0

        /** Maximaler Abstand der Meldung zur Route. */
        const val TRAFFIC_ROUTE_TOLERANCE_M = 60.0

        /** Oeffnungswinkel des Warnkegels in Fahrtrichtung. */
        const val TRAFFIC_AHEAD_ANGLE_DEG = 75.0

        /**
         * Ab dieser Abweichung zwischen Fahrzeugkurs und Abschnittsrichtung
         * gilt eine Meldung als Gegenrichtung und wird ausgeblendet.
         */
        const val TRAFFIC_OPPOSITE_ANGLE_DEG = 100.0

        /** Mindestpause zwischen zwei Baustellen-Abfragen (Landstrassen, OSM). */
        const val ROADWORKS_MIN_INTERVAL_MS = 120_000L

        /** Baustellen erst nach dieser Strecke neu laden (Landstrassen, OSM). */
        const val ROADWORKS_REFRESH_DISTANCE_M = 3_000.0

        /**
         * TomTom hoechstens alle 15 Minuten abfragen, um das kostenlose
         * Kontingent zu schonen.
         */
        const val TOMTOM_MIN_INTERVAL_MS = 15 * 60_000L

        /** TomTom erst nach dieser Strecke neu abfragen. */
        const val TOMTOM_REFRESH_DISTANCE_M = 10_000.0

        /** Maximale Ausdehnung der Routen-Bounding-Box in Grad (~60 km). */
        const val TOMTOM_MAX_BBOX_SPAN_DEG = 0.6

        /** Rand um die Routen-Bounding-Box in Grad. */
        const val TOMTOM_BBOX_PADDING_DEG = 0.02

        /** Radius des TomTom-Umkreises ohne (passende) Route in Grad. */
        const val TOMTOM_AREA_RADIUS_DEG = 0.15

        /** Verkehrsliste erst nach dieser Strecke neu berechnen. */
        const val TRAFFIC_LIST_REFRESH_DISTANCE_M = 1_000.0

        /** Hoechstzahl der Autobahnen, fuer die Parkplaetze geladen werden. */
        const val MAX_OFFICIAL_PARKING_ROADS = 6

        /** Offizielle Parkplaetze ohne Route im Umkreis anzeigen. */
        const val OFFICIAL_PARKING_RADIUS_M = 60_000.0

        /** Maximaler Abstand offizieller Parkplaetze zur Route. */
        const val OFFICIAL_PARKING_ROUTE_TOLERANCE_M = 3_000.0

        /** Abstand, ab dem ein OSM-Parkplatz als Dublette gilt. */
        const val OFFICIAL_PARKING_DUPLICATE_M = 120.0

        /** Mindestpause zwischen zwei LKW-Punkt-Abfragen. */
        const val POI_MIN_INTERVAL_MS = 180_000L

        /** LKW-Punkte erst nach dieser Strecke neu laden. */
        const val POI_REFRESH_DISTANCE_M = 4_000.0

        /** Umkreis, in dem Tankpool24-Stationen angezeigt werden. */
        const val TANKPOOL_RADIUS_M = 12_000.0

        /** Umkreis der Tankpool24-Liste ohne aktive Zielfuehrung. */
        const val TANKPOOL_LIST_RADIUS_M = 100_000.0

        /** Umkreis der Tankpool24-Liste um die Route (bei aktiver Zielfuehrung). */
        const val TANKPOOL_ROUTE_RADIUS_M = 15_000.0

        /** Tankpool24-Liste erst nach dieser Strecke neu berechnen. */
        const val TANKPOOL_LIST_REFRESH_DISTANCE_M = 5_000.0

        /** Mindestpause zwischen zwei Hoehen-Abfragen. */
        const val HEIGHT_MIN_INTERVAL_MS = 180_000L

        /** Hoehen erst nach dieser Strecke neu laden. */
        const val HEIGHT_REFRESH_DISTANCE_M = 2_000.0

        /** Warnabstand vor einer Durchfahrtshoehe. */
        const val HEIGHT_WARN_DISTANCE_M = 800.0

        /** Ab diesem Abstand wird die Hoehe einmal angesagt. */
        const val HEIGHT_ANNOUNCE_DISTANCE_M = 500.0

        /** Maximaler Abstand der Hoehe zur Route. */
        const val HEIGHT_ROUTE_TOLERANCE_M = 40.0

        /** Oeffnungswinkel des Warnkegels in Fahrtrichtung. */
        const val HEIGHT_AHEAD_ANGLE_DEG = 70.0
    }
}

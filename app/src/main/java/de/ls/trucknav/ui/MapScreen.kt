package de.ls.trucknav.ui

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.ForkLeft
import androidx.compose.material.icons.filled.ForkRight
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.LocalShipping
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Straight
import androidx.compose.material.icons.filled.TurnLeft
import androidx.compose.material.icons.filled.TurnRight
import androidx.compose.material.icons.filled.TurnSharpLeft
import androidx.compose.material.icons.filled.TurnSharpRight
import androidx.compose.material.icons.filled.TurnSlightLeft
import androidx.compose.material.icons.filled.TurnSlightRight
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material.icons.filled.UTurnLeft
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import de.ls.trucknav.R
import de.ls.trucknav.data.VehicleMode
import de.ls.trucknav.model.HeightRestriction
import de.ls.trucknav.model.JunctionSign
import de.ls.trucknav.model.LaneGuide
import de.ls.trucknav.model.Maneuver
import de.ls.trucknav.model.Place
import de.ls.trucknav.model.RoadClass
import de.ls.trucknav.model.RoadRef
import de.ls.trucknav.model.SpeedCamera
import de.ls.trucknav.model.TrafficKind
import de.ls.trucknav.model.TrafficSource
import de.ls.trucknav.model.TrafficWarning
import de.ls.trucknav.model.TruckPoi
import de.ls.trucknav.model.TruckPoiKind
import de.ls.trucknav.nav.NavUpdate
import de.ls.trucknav.ui.components.SpeedLimitSign
import de.ls.trucknav.ui.components.WarningTriangle
import de.ls.trucknav.ui.map.MapControls
import de.ls.trucknav.ui.map.TruckMapView
import de.ls.trucknav.ui.theme.AppBackground
import de.ls.trucknav.ui.theme.AppDanger
import de.ls.trucknav.ui.theme.AppPrimary
import de.ls.trucknav.ui.theme.AppRouteAlternate
import de.ls.trucknav.ui.theme.AppSecondary
import de.ls.trucknav.ui.theme.AppSurface
import de.ls.trucknav.ui.theme.AppSurfaceVariant
import de.ls.trucknav.ui.theme.AppText
import de.ls.trucknav.ui.theme.AppTextMuted
import de.ls.trucknav.util.formatDistance
import de.ls.trucknav.util.formatDuration
import de.ls.trucknav.util.formatEta
import de.ls.trucknav.util.formatSpeed
import kotlin.math.roundToInt

@Composable
fun MapScreen(viewModel: MainViewModel = viewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var recenterSignal by remember { mutableIntStateOf(0) }
    val mapControls = remember { MapControls() }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        val granted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onPermissionResult(granted)
    }

    LaunchedEffect(Unit) {
        if (viewModel.hasLocationPermission()) {
            viewModel.onPermissionResult(true)
        } else {
            permissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION,
                )
            )
        }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.onResume()
                Lifecycle.Event.ON_PAUSE -> viewModel.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val view = LocalView.current
    // Der Bildschirm bleibt an, solange die App sichtbar ist – nicht nur
    // waehrend der Zielfuehrung. Die Ansicht existiert nur im Vordergrund,
    // im Hintergrund greift die Bildschirmsperre wieder.
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(notice)
        viewModel.clearNotice()
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(AppBackground)
    ) {
        // Im Querformat auf dem Handy (breit, aber niedrig) werden die
        // schwebenden Karten links in einer Spalte angeordnet; rechts bleibt
        // die Karte sichtbar. Sonst wirkt alles in die Bildschirmmitte
        // gequetscht, waehrend links und rechts viel Flaeche leer bleibt.
        val compactHeight = maxHeight < COMPACT_HEIGHT_MIN
        val landscapeColumn = compactHeight && maxWidth >= LARGE_SCREEN_MIN_WIDTH
        // Auf grossen Bildschirmen (Tablet) die Karten in der Breite begrenzen
        // und zentrieren, statt ueber die volle Breite zu strecken.
        val panelWidth = if (landscapeColumn || maxWidth >= LARGE_SCREEN_MIN_WIDTH) {
            Modifier.widthIn(max = PANEL_MAX_WIDTH)
        } else {
            Modifier
        }
        val topPanelAlignment = if (landscapeColumn) Alignment.TopStart else Alignment.TopCenter
        val bottomPanelAlignment = if (landscapeColumn) Alignment.BottomStart else Alignment.BottomCenter
        // Im Querformat belegt die linke Spalte die halbe Breite: die Karte
        // wird entsprechend nach rechts verschoben, damit die eigene Position
        // neben den Karten und nicht dahinter liegt.
        val mapStartPadding = if (landscapeColumn) PANEL_MAX_WIDTH else 0.dp
        // Im Querformat (bzw. auf niedrigen Bildschirmen) teilen sich die obere
        // und die untere Karte die Hoehe. Beide werden auf denselben Anteil
        // begrenzt – abzueglich eines Puffers fuer Status-/Navigationsleiste und
        // Innenabstaende – damit sie sich nicht ueberlagern und dazwischen noch
        // ein Stueck Karte sichtbar bleibt.
        val compactPanelMax = (maxHeight * 0.5f - 56.dp).coerceAtLeast(120.dp)
        // Fuer den Kartenabstand wird die tatsaechlich gemessene Hoehe der
        // schwebenden Karten verwendet. So bleibt die eigene Position im freien
        // Streifen zwischen beiden Karten sichtbar und die Karte behaelt
        // trotzdem so viel Flaeche wie moeglich (statt pauschal um die
        // Obergrenze beider Karten verkleinert zu werden). Vor der ersten
        // Messung dient die Obergrenze als Naeherung.
        val density = LocalDensity.current
        var topPanelHeight by remember { mutableStateOf(0.dp) }
        var bottomPanelHeight by remember { mutableStateOf(0.dp) }
        val mapTopPadding = when {
            !compactHeight -> 150.dp
            topPanelHeight > 0.dp -> topPanelHeight + 8.dp
            else -> compactPanelMax
        }
        val mapBottomPadding = when {
            !compactHeight -> if (state.navActive) 190.dp else 250.dp
            bottomPanelHeight > 0.dp -> bottomPanelHeight + 8.dp
            else -> compactPanelMax
        }

        TruckMapView(
            state = state,
            modifier = Modifier.fillMaxSize(),
            recenterSignal = recenterSignal,
            controls = mapControls,
            topPadding = mapTopPadding,
            bottomPadding = mapBottomPadding,
            startPadding = mapStartPadding,
            onPoiTap = viewModel::selectPoi,
        )

        Text(
            text = "© OpenStreetMap-Mitwirkende",
            style = MaterialTheme.typography.labelSmall,
            color = AppTextMuted.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = if (compactHeight) 52.dp else 78.dp, end = 18.dp),
        )

        if (!state.navActive) {
            TopBar(
                state = state,
                onSearch = viewModel::openSearch,
                onSettings = viewModel::openSettings,
                onToggleMode = viewModel::toggleVehicleMode,
                onClear = viewModel::clearDestination,
                modifier = Modifier
                    .align(topPanelAlignment)
                    .then(panelWidth),
            )
        } else {
            Column(
                modifier = Modifier
                    .align(topPanelAlignment)
                    .then(panelWidth)
                    .fillMaxWidth()
                    .onSizeChanged { topPanelHeight = (it.height / density.density).dp }
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .then(
                        if (compactHeight) {
                            Modifier
                                .heightIn(max = compactPanelMax)
                                .verticalScroll(rememberScrollState())
                        } else {
                            Modifier
                        }
                    )
            ) {
                InstructionCard(state)
                val nav = state.nav
                val maneuver = nav?.nextManeuver
                val showLanes = !state.arrived && nav != null && !nav.offRoute &&
                    maneuver != null &&
                    nav.distanceToManeuver <= LANE_GUIDE_DISTANCE_M &&
                    (maneuver.lanes.size >= 2 || maneuver.sign != null)
                if (showLanes) {
                    Spacer(Modifier.height(8.dp))
                    LaneGuidancePanel(
                        maneuver = maneuver,
                        distance = nav.distanceToManeuver,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(bottomPanelAlignment)
                .then(panelWidth)
                .fillMaxWidth()
                .onSizeChanged { bottomPanelHeight = (it.height / density.density).dp }
                // Nur die untere Navigationsleiste beruecksichtigen: im
                // Querformat sitzt sie seitlich, und ein seitlicher Abstand
                // wuerde die zentrierte Karte unsymmetrisch verschieben.
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(12.dp)
                .then(
                    if (compactHeight) {
                        Modifier
                            .heightIn(max = compactPanelMax)
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier
                    }
                )
        ) {
            state.selectedPoi?.let { poi ->
                PoiInfoCard(
                    poi = poi,
                    onRoute = { viewModel.routeToPoi(poi) },
                    onDismiss = { viewModel.selectPoi(null) },
                )
                Spacer(Modifier.height(8.dp))
            }

            state.heightWarning?.let { restriction ->
                HeightWarningBanner(
                    restriction = restriction,
                    distance = state.heightWarningDistance,
                )
                Spacer(Modifier.height(8.dp))
            }

            state.trafficWarning?.let { warning ->
                TrafficWarningBanner(
                    warning = warning,
                    distance = state.trafficWarningDistance,
                )
                Spacer(Modifier.height(8.dp))
            }

            state.cameraWarning?.let { camera ->
                CameraWarningBanner(
                    camera = camera,
                    distance = state.cameraWarningDistance,
                )
                Spacer(Modifier.height(8.dp))
            }

            // Zentrieren ist immer erreichbar, auch ohne aktive Zielfuehrung.
            // Waehrend der Navigation sitzt der Button im NavDashboard.
            if (!state.navActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom,
                ) {
                    if (state.location != null) {
                        SpeedBadge(state)
                    } else {
                        Spacer(Modifier.width(0.dp))
                    }
                    RoundIconButton(
                        imageVector = Icons.Filled.MyLocation,
                        contentDescription = "Auf Position zentrieren",
                        onClick = { recenterSignal++ },
                    )
                }
                if (state.route != null || state.routing || state.destination != null) {
                    Spacer(Modifier.height(8.dp))
                }
            }

            when {
                state.navActive -> NavDashboard(
                    state = state,
                    onStop = viewModel::stopNavigation,
                    onToggleVoice = viewModel::toggleVoice,
                    onRecenter = { recenterSignal++ },
                    onTraffic = viewModel::openTrafficList,
                )

                state.route != null -> RouteCard(
                    state = state,
                    onStart = viewModel::startNavigation,
                    onClear = viewModel::clearDestination,
                    onToggleFavorite = viewModel::toggleFavorite,
                    onSelectRoute = viewModel::selectRoute,
                    onOpenTraffic = viewModel::openTrafficList,
                    compact = compactHeight,
                )

                state.destination != null && state.routeError != null -> ErrorCard(
                    message = state.routeError ?: "",
                    onRetry = viewModel::retryRoute,
                    onCancel = viewModel::clearDestination,
                )

                state.routing || state.destination != null -> RoutingCard(state)
            }
        }

        // Zoom, Kompass und Tankpool24 am rechten Rand – immer erreichbar.
        MapControlButtons(
            controls = mapControls,
            tankpoolActive = state.showTankpoolList,
            onTankpool = viewModel::openTankpoolList,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                // Im Querformat sitzt die System-Navigationsleiste bzw. eine
                // Display-Aussparung seitlich; ohne diese Abstaende laegen die
                // Schaltflaechen darunter.
                .navigationBarsPadding()
                .displayCutoutPadding()
                .padding(end = 12.dp),
        )

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(
                    bottom = if (compactHeight) 150.dp else 220.dp,
                    start = 16.dp,
                    end = 16.dp,
                ),
        )
        if (state.arrived && state.navActive) {
            ArrivalOverlay(
                destinationName = state.destination?.name,
                onStop = viewModel::stopNavigation,
            )
        }

        if (state.showSearch) {
            SearchSheet(
                state = state,
                onQueryChange = viewModel::onQueryChange,
                onSelect = viewModel::selectDestination,
                onToggleFavorite = viewModel::toggleFavorite,
                onClearHistory = viewModel::clearHistory,
                onDismiss = viewModel::closeSearch,
            )
        }

        if (state.showTankpoolList) {
            TankpoolListSheet(
                state = state,
                onSelect = viewModel::routeToPoi,
                onDismiss = viewModel::closeTankpoolList,
            )
        }

        if (state.showTrafficList) {
            TrafficListSheet(
                state = state,
                onDismiss = viewModel::closeTrafficList,
            )
        }

        if (state.showSettings) {
            SettingsSheet(
                state = state,
                onSave = { profile, options ->
                    viewModel.saveProfile(profile)
                    viewModel.saveAppSettings(
                        routingUrl = options.routingUrl,
                        tomtomApiKey = options.tomtomApiKey,
                        vehicleMode = options.vehicleMode,
                        carFallback = options.carFallback,
                        cameraWarnings = options.cameraWarnings,
                        trafficWarnings = options.trafficWarnings,
                        truckPois = options.truckPois,
                        tankpoolPois = options.tankpoolPois,
                        heightWarnings = options.heightWarnings,
                        mapStyleMode = options.mapStyleMode,
                    )
                    if (options.voiceEnabled != state.voiceEnabled) viewModel.toggleVoice()
                    viewModel.closeSettings()
                },
                onCheckUpdates = { viewModel.checkForUpdates(manual = true) },
                onInstallUpdate = viewModel::installUpdate,
                onDismiss = viewModel::closeSettings,
            )
        }

        if (state.showUpdateDialog) {
            UpdateDialog(
                state = state,
                onInstall = viewModel::installUpdate,
                onDismiss = viewModel::dismissUpdateDialog,
            )
        }
    }
}

@Composable
private fun TopBar(
    state: UiState,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onToggleMode: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Surface(
                shape = CircleShape,
                color = AppSurface,
                shadowElevation = 6.dp,
            ) {
                IconButton(
                    onClick = onSettings,
                    modifier = Modifier.size(52.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocalShipping,
                        contentDescription = "LKW-Profil und Einstellungen",
                        tint = AppPrimary,
                    )
                }
            }

            Spacer(Modifier.width(8.dp))

            Surface(
                shape = RoundedCornerShape(26.dp),
                color = AppSurface,
                shadowElevation = 6.dp,
                modifier = Modifier
                    .weight(1f)
                    .clickable(onClick = onSearch),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Search,
                        contentDescription = null,
                        tint = AppTextMuted,
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = state.destination?.name ?: "Ziel suchen",
                        style = MaterialTheme.typography.titleMedium,
                        color = if (state.destination != null) AppText else AppTextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            if (state.destination != null) {
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = CircleShape,
                    color = AppSurface,
                    shadowElevation = 6.dp,
                ) {
                    IconButton(
                        onClick = onClear,
                        modifier = Modifier.size(52.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Ziel entfernen",
                            tint = AppTextMuted,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            state.speedLimitKmh?.let { limit ->
                SpeedLimitSign(limitKmh = limit, size = 32.dp)
            }
            VehicleModePill(state = state, onToggle = onToggleMode)
            InfoPill(
                text = when {
                    state.location == null -> "GPS wird gesucht …"
                    else -> "GPS ±${state.accuracy.roundToInt()} m"
                },
                warning = state.location == null,
            )
        }
    }
}

@Composable
private fun InfoPill(text: String, warning: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(50),
        color = AppSurfaceVariant.copy(alpha = 0.94f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (warning) AppSecondary else AppTextMuted,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * Zeigt den aktiven Fahrzeugmodus und schaltet beim Antippen zwischen LKW und
 * PKW um (Kurzwahl ohne die Einstellungen zu oeffnen).
 */
@Composable
private fun VehicleModePill(state: UiState, onToggle: () -> Unit) {
    val car = state.vehicleMode == VehicleMode.CAR
    Surface(
        shape = RoundedCornerShape(50),
        color = if (car) AppSurfaceVariant.copy(alpha = 0.94f) else AppPrimary,
        modifier = Modifier.clickable(onClick = onToggle),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (car) Icons.Filled.DirectionsCar else Icons.Filled.LocalShipping,
                contentDescription = "Fahrzeugmodus umschalten",
                tint = if (car) AppTextMuted else Color.White,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = if (car) {
                    "PKW"
                } else {
                    String.format(
                        java.util.Locale.GERMANY,
                        "LKW %.1f m · %.0f t",
                        state.profile.height,
                        state.profile.weight,
                    )
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (car) AppTextMuted else Color.White,
            )
        }
    }
}

/** Dauerhafte Geschwindigkeitsanzeige unten links (auch ohne Navigation). */
@Composable
private fun SpeedBadge(state: UiState) {
    val over = state.speedLimitKmh != null && state.speedKmh > state.speedLimitKmh + 3
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = AppSurface,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                text = state.speedKmh.roundToInt().toString(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = if (over) AppDanger else AppText,
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "km/h",
                style = MaterialTheme.typography.labelSmall,
                color = AppTextMuted,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
    }
}

/** Zoom-, Kompass- und Tankpool24-Schaltflaechen am rechten Kartenrand. */
@Composable
private fun MapControlButtons(
    controls: MapControls,
    tankpoolActive: Boolean,
    onTankpool: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RoundIconButton(
            imageVector = Icons.Filled.Explore,
            contentDescription = if (controls.northUp) {
                "In Fahrtrichtung ausrichten"
            } else {
                "Nach Norden ausrichten"
            },
            active = controls.northUp,
            size = 48.dp,
            onClick = { controls.compass() },
        )
        RoundIconButton(
            imageVector = Icons.Filled.Add,
            contentDescription = "Vergrößern",
            size = 48.dp,
            onClick = { controls.zoomIn() },
        )
        RoundIconButton(
            imageVector = Icons.Filled.Remove,
            contentDescription = "Verkleinern",
            size = 48.dp,
            onClick = { controls.zoomOut() },
        )
        TankpoolButton(
            active = tankpoolActive,
            onClick = onTankpool,
        )
    }
}

/**
 * Tankpool24-Schaltflaeche: weisser Kreis mit rotem Rand und dem eigenen Logo –
 * passend zum Tankpool24-Kartenmarker und zum uebrigen Rot der Bedienelemente.
 */
@Composable
private fun TankpoolButton(
    active: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = Color.White,
        border = BorderStroke(if (active) 3.dp else 2.dp, AppPrimary),
        shadowElevation = 6.dp,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(48.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.tankpool24_logo),
                contentDescription = "Tankpool24-Stationen",
                modifier = Modifier.size(30.dp),
            )
        }
    }
}

/**
 * Runde Schaltflaeche in der UI-Farbe (Rot) mit weissem Symbol.
 * [active] kennzeichnet einen aktiven Zustand zusaetzlich mit weissem Rand.
 */
@Composable
private fun RoundIconButton(
    imageVector: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    size: Dp = 52.dp,
    active: Boolean = false,
) {
    Surface(
        shape = CircleShape,
        color = AppPrimary,
        border = if (active) BorderStroke(2.dp, Color.White) else null,
        shadowElevation = 6.dp,
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(size),
        ) {
            Icon(
                imageVector = imageVector,
                contentDescription = contentDescription,
                tint = Color.White,
            )
        }
    }
}

@Composable
private fun InstructionCard(state: UiState) {
    val nav = state.nav
    val maneuver = nav?.nextManeuver
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = AppSurface,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(AppPrimary),
                contentAlignment = Alignment.Center,
            ) {
                ManeuverGlyph(
                    type = maneuver?.type ?: 0,
                    roundaboutExit = maneuver?.roundaboutExit,
                    size = 38.dp,
                    tint = Color.White,
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = when {
                        state.arrived -> "Ziel erreicht"
                        nav == null -> "Navigation startet …"
                        nav.distanceToManeuver < 35.0 -> "Jetzt"
                        else -> "In ${formatDistance(nav.distanceToManeuver)}"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                )
                Text(
                    text = maneuver?.instruction ?: "Route wird geladen",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (nav != null && !state.arrived) {
                    Text(
                        text = "Noch ${formatDistance(nav.remainingDistance)} · Ankunft ${formatEta(nav.remainingTime)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = AppTextMuted,
                    )
                }
                if (state.routing || nav?.offRoute == true) {
                    Text(
                        text = if (state.routing) {
                            "Route wird neu berechnet …"
                        } else {
                            "Route verlassen – Neuberechnung läuft"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = AppSecondary,
                    )
                }
            }
            state.speedLimitKmh?.let { limit ->
                Spacer(Modifier.width(12.dp))
                SpeedLimitSign(limitKmh = limit, size = 54.dp)
            }
        }
    }
}

/**
 * Zeigt die zu nehmende Spur an der naechsten Verzweigung sowie eine
 * generierte Beschilderung (z. B. Autobahn-Ausfahrt).
 */
@Composable
private fun LaneGuidancePanel(maneuver: Maneuver, distance: Double) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppSurface,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (distance < 35.0) "Jetzt" else "In ${formatDistance(distance)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = AppSecondary,
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = maneuver.instruction,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            maneuver.sign?.let { sign ->
                Spacer(Modifier.height(10.dp))
                JunctionSignView(sign)
            }
            if (maneuver.lanes.size >= 2) {
                Spacer(Modifier.height(10.dp))
                LaneRow(maneuver.lanes)
            }
        }
    }
}

/** Reihe von Spur-Pfeilen; die aktive Spur ist rot hervorgehoben. */
@Composable
private fun LaneRow(lanes: List<LaneGuide>) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        lanes.forEach { lane ->
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (lane.active) AppPrimary else AppSurfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = laneIcon(lane.directions),
                        contentDescription = null,
                        tint = if (lane.active) Color.White else AppTextMuted,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
        }
    }
}

/**
 * Generiertes Schild: Die Grundfarbe richtet sich nach der Strasse, auf der
 * man sich befindet; die Nummern der Zielstrasse erscheinen als eingebettete
 * Logos in ihrer eigenen Farbe (StVO-Beschilderung).
 */
@Composable
private fun JunctionSignView(sign: JunctionSign) {
    val (background, onBase) = roadClassColors(sign.currentRoad)
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = background,
        border = BorderStroke(2.dp, onBase),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            sign.exitNumber?.let { number ->
                Surface(
                    shape = RoundedCornerShape(4.dp),
                    color = Color.White,
                ) {
                    Text(
                        text = number,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.Black,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
            }
            Column {
                if (sign.branch.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        sign.branch.forEach { ref ->
                            RoadBadge(ref)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
                val targets = sign.toward.ifEmpty { listOfNotNull(sign.name) }
                if (targets.isEmpty()) {
                    Text(
                        text = "Ausfahrt",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = onBase,
                    )
                } else {
                    targets.forEach { target ->
                        Text(
                            text = target,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = onBase,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/** Eingebettetes Strassennummern-Logo (z. B. gelbes "B 6" oder blaues "A 27"). */
@Composable
private fun RoadBadge(ref: RoadRef) {
    val (chipBackground, chipText) = roadClassColors(ref.roadClass)
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = chipBackground,
        border = BorderStroke(1.dp, chipText),
    ) {
        Text(
            text = ref.text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = chipText,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
        )
    }
}

/** Grundfarbe und Schriftfarbe einer Strassenklasse (StVO-Beschilderung). */
private fun roadClassColors(roadClass: RoadClass): Pair<Color, Color> = when (roadClass) {
    RoadClass.AUTOBAHN -> AutobahnBlue to Color.White
    RoadClass.EUROPASTRASSE -> EuropaGreen to Color.White
    // Bundes-, Land- und Kreisstrassen sind gelb/schwarz; ohne Kennung bleibt
    // es ebenfalls beim gelben Schild.
    RoadClass.BUNDESSTRASSE,
    RoadClass.LANDSTRASSE,
    RoadClass.KREISSTRASSE,
    RoadClass.OTHER,
    -> BundesYellow to Color.Black
}

/** Fahrtrichtung (Bitmaske) -> passendes Material-Symbol. */
private fun laneIcon(directions: Int): ImageVector =
    when (LaneGuide.primaryDirection(directions)) {
        LaneGuide.U_TURN -> Icons.Filled.UTurnLeft
        LaneGuide.SHARP_LEFT -> Icons.Filled.TurnSharpLeft
        LaneGuide.SHARP_RIGHT -> Icons.Filled.TurnSharpRight
        LaneGuide.LEFT -> Icons.Filled.TurnLeft
        LaneGuide.RIGHT -> Icons.Filled.TurnRight
        LaneGuide.SLIGHT_LEFT -> Icons.Filled.TurnSlightLeft
        LaneGuide.SLIGHT_RIGHT -> Icons.Filled.TurnSlightRight
        LaneGuide.MERGE_LEFT -> Icons.Filled.ForkLeft
        LaneGuide.MERGE_RIGHT -> Icons.Filled.ForkRight
        else -> Icons.Filled.Straight
    }

@Composable
private fun RouteCard(
    state: UiState,
    onStart: () -> Unit,
    onClear: () -> Unit,
    onToggleFavorite: (Place) -> Unit,
    onSelectRoute: (Int) -> Unit,
    onOpenTraffic: () -> Unit,
    compact: Boolean,
) {
    val route = state.route ?: return
    val destination = state.destination
    val isFavorite = destination != null && state.favorites.any { it == destination }
    Surface(
        shape = RoundedCornerShape(if (compact) 20.dp else 26.dp),
        color = AppSurface,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(if (compact) 14.dp else 18.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = state.destination?.name ?: "Ziel",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = AppText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!state.destination?.subtitle.isNullOrBlank()) {
                        Text(
                            text = state.destination?.subtitle.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = AppTextMuted,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (!route.truckUsed) {
                    WarningPill("PKW-Route")
                }
                if (destination != null) {
                    IconButton(onClick = { onToggleFavorite(destination) }) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (isFavorite) {
                                "Favorit entfernen"
                            } else {
                                "Als Favorit speichern"
                            },
                            tint = if (isFavorite) AppPrimary else AppTextMuted,
                        )
                    }
                }
            }

            Spacer(Modifier.height(if (compact) 8.dp else 12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = formatDistance(route.distance),
                    style = if (compact) {
                        MaterialTheme.typography.headlineSmall
                    } else {
                        MaterialTheme.typography.headlineMedium
                    },
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = formatDuration(route.time),
                        style = MaterialTheme.typography.titleMedium,
                        color = AppText,
                    )
                    Text(
                        text = "Ankunft ${formatEta(route.time)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTextMuted,
                    )
                }
            }

            if (state.routeOptions.size > 1) {
                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))
                Text(
                    text = "Routenvorschläge",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppTextMuted,
                )
                Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
                // Feste Reihenfolge: schnellste, kuerzeste, dann Alternativen.
                // Der Originalindex bleibt in [RouteOptionEntry.index] erhalten,
                // damit die Auswahl (selectedRouteIndex) stimmt.
                val entries = labelRouteOptions(state.routeOptions)
                if (compact) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        entries.forEach { entry ->
                            CompactRouteOption(
                                label = entry.label,
                                distance = entry.route.distance,
                                time = entry.route.time,
                                active = entry.index == state.selectedRouteIndex,
                                onClick = { onSelectRoute(entry.index) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                } else {
                    entries.forEachIndexed { position, entry ->
                        RouteOptionRow(
                            label = entry.label,
                            distance = entry.route.distance,
                            time = entry.route.time,
                            active = entry.index == state.selectedRouteIndex,
                            onClick = { onSelectRoute(entry.index) },
                        )
                        if (position != entries.lastIndex) {
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }
            }

            if (state.trafficEnabled) {
                Spacer(Modifier.height(if (compact) 8.dp else 10.dp))
                OutlinedButton(
                    onClick = onOpenTraffic,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (compact) 42.dp else 48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(Icons.Filled.Traffic, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    val count = state.trafficEntries.size
                    Text(
                        if (count > 0) "Verkehrsmeldungen auf der Route ($count)"
                        else "Verkehrsmeldungen auf der Route",
                    )
                }
            }

            Spacer(Modifier.height(if (compact) 4.dp else 6.dp))
            Text(
                text = if (state.vehicleMode == VehicleMode.CAR) {
                    "PKW-Modus"
                } else {
                    "LKW-Profil: ${state.profile.summary()}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted,
            )

            if (state.routing) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }

            Spacer(Modifier.height(if (compact) 10.dp else 14.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onStart,
                    modifier = Modifier
                        .weight(1f)
                        .height(if (compact) 46.dp else 54.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Navigation starten", style = MaterialTheme.typography.titleMedium)
                }
                OutlinedButton(
                    onClick = onClear,
                    modifier = Modifier.height(if (compact) 46.dp else 54.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Verwerfen")
                }
            }

            Spacer(Modifier.height(if (compact) 6.dp else 8.dp))
            Text(
                text = "Karten- und Routendaten: OpenStreetMap. Beschilderung hat Vorrang.",
                style = MaterialTheme.typography.labelSmall,
                color = AppTextMuted,
            )
        }
    }
}

/**
 * Eine Zeile in der Liste der Routenvorschlaege: aktive Route in Dunkelrot,
 * Ausweichrouten in Hellrot. Tippen waehlt die Route aus.
 */
/**
 * Kompakte Routenvorschlags-Kachel fuer das Querformat: drei Vorschlaege
 * nebeneinander, damit die Karte nicht zugebaut wird.
 */
@Composable
private fun CompactRouteOption(
    label: String,
    distance: Double,
    time: Double,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = if (active) AppPrimary else AppRouteAlternate
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) AppPrimary.copy(alpha = 0.16f) else AppSurfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(if (active) 2.dp else 1.dp, accent),
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = "${formatDistance(distance)} · ${formatDuration(time)}",
                style = MaterialTheme.typography.labelSmall,
                color = if (active) AppText else AppTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RouteOptionRow(
    label: String,
    distance: Double,
    time: Double,
    active: Boolean,
    onClick: () -> Unit,
) {    val accent = if (active) AppPrimary else AppRouteAlternate
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) AppPrimary.copy(alpha = 0.16f) else AppSurfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(if (active) 2.dp else 1.dp, accent),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = AppText,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${formatDistance(distance)} · ${formatDuration(time)}",
                style = MaterialTheme.typography.titleSmall,
                color = if (active) AppText else AppTextMuted,
            )
        }
    }
}

@Composable
private fun NavDashboard(
    state: UiState,
    onStop: () -> Unit,
    onToggleVoice: () -> Unit,
    onRecenter: () -> Unit,
    onTraffic: () -> Unit,
) {
    val nav = state.nav
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = AppSurface,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                StatItem(
                    value = nav?.let { formatDistance(it.remainingDistance) } ?: "–",
                    label = "verbleibend",
                    modifier = Modifier.weight(1f),
                )
                StatItem(
                    value = nav?.let { formatDuration(it.remainingTime) } ?: "–",
                    label = "Fahrzeit",
                    modifier = Modifier.weight(1f),
                )
                StatItem(
                    value = nav?.let { formatEta(it.remainingTime) } ?: "–",
                    label = "Ankunft",
                    modifier = Modifier.weight(1f),
                )
                StatItem(
                    value = formatSpeed(state.speedKmh),
                    label = "aktuell",
                    modifier = Modifier.weight(1f),
                    valueColor = if (state.speedLimitKmh != null &&
                        state.speedKmh > state.speedLimitKmh + 3
                    ) {
                        AppDanger
                    } else {
                        AppText
                    },
                )
            }

            if (nav?.offRoute == true) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    WarningTriangle(size = 18.dp)
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Route wird neu berechnet …",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppSecondary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Navigation beenden")
                }
                if (state.trafficEnabled) {
                    RoundIconButton(
                        imageVector = Icons.Filled.Traffic,
                        contentDescription = "Verkehrsmeldungen auf der Route",
                        onClick = onTraffic,
                    )
                }
                RoundIconButton(
                    imageVector = if (state.voiceEnabled) {
                        Icons.Filled.VolumeUp
                    } else {
                        Icons.Filled.VolumeOff
                    },
                    contentDescription = if (state.voiceEnabled) "Sprachansage aus" else "Sprachansage an",
                    onClick = onToggleVoice,
                )
                RoundIconButton(
                    imageVector = Icons.Filled.MyLocation,
                    contentDescription = "Auf Position zentrieren",
                    onClick = onRecenter,
                )
            }
        }
    }
}

/**
 * Info-Karte zu einem angetippten LKW-Punkt: Name, Anschrift und ein Knopf,
 * der direkt eine Route dorthin plant.
 */
@Composable
private fun PoiInfoCard(
    poi: TruckPoi,
    onRoute: () -> Unit,
    onDismiss: () -> Unit,
) {
    val tankpool = poi.kind == TruckPoiKind.TANKPOOL24
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppSurface,
        shadowElevation = 12.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(AppPrimary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (tankpool) {
                            Icons.Filled.LocalGasStation
                        } else {
                            Icons.Filled.LocalShipping
                        },
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = poi.name ?: poiKindLabel(poi.kind),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = poi.address ?: poiKindLabel(poi.kind),
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTextMuted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = "Info schließen",
                        tint = AppTextMuted,
                    )
                }
            }
            if (poi.kind == TruckPoiKind.PARKING_OFFICIAL) {
                Spacer(Modifier.height(10.dp))
                if (poi.capacity != null) {
                    Text(
                        text = "LKW-Stellplätze: ${poi.capacity}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = AppText,
                    )
                }
                if (poi.amenities.isNotEmpty()) {
                    Text(
                        text = poi.amenities.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTextMuted,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onRoute,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(Icons.Filled.Directions, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Route dorthin", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** Anzeigename der Punkt-Art, wenn kein eigener Name vorliegt. */
private fun poiKindLabel(kind: TruckPoiKind): String = when (kind) {
    TruckPoiKind.PARKING -> "LKW-Parkplatz"
    TruckPoiKind.PARKING_OFFICIAL -> "Offizieller LKW-Parkplatz"
    TruckPoiKind.REST -> "Raststätte"
    TruckPoiKind.FUEL -> "Tankstelle"
    TruckPoiKind.TANKPOOL24 -> "Tankpool24-Station"
}

@Composable
private fun CameraWarningBanner(camera: SpeedCamera, distance: Double) {    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppSurface,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WarningTriangle(size = 34.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Blitzer in ${formatDistance(distance)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                    maxLines = 1,
                )
                Text(
                    text = camera.maxSpeedKmh?.let { "erlaubt $it km/h · OpenStreetMap" }
                        ?: "Geschwindigkeitskontrolle · OpenStreetMap",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TrafficWarningBanner(warning: TrafficWarning, distance: Double) {
    val label = when {
        warning.blocked -> "Sperrung"
        warning.kind == TrafficKind.CLOSURE -> "Sperrung"
        warning.jam -> "Stau"
        warning.kind == TrafficKind.ROADWORKS -> "Baustelle"
        else -> "Verkehrsmeldung"
    }
    val detail = buildString {
        append(warning.subtitle ?: warning.title)
        if (warning.jam && warning.averageSpeedKmh != null) {
            append(" · Ø ${warning.averageSpeedKmh} km/h")
        }
        if (warning.delayMinutes != null && warning.delayMinutes > 0) {
            append(" · +${warning.delayMinutes} min")
        }
        append(" · ${trafficSourceLabel(warning.source)}")
    }
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppSurface,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WarningTriangle(size = 30.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$label in ${formatDistance(distance)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                    maxLines = 1,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Anzeigename der Verkehrsquelle. */
internal fun trafficSourceLabel(source: TrafficSource): String = when (source) {
    TrafficSource.AUTOBAHN -> "Autobahn GmbH"
    TrafficSource.TOMTOM -> "TomTom"
    TrafficSource.OSM -> "OpenStreetMap"
}

@Composable
private fun HeightWarningBanner(restriction: HeightRestriction, distance: Double) {    val height = String.format(java.util.Locale.GERMANY, "%.2f", restriction.maxHeightM)
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = AppSurface,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WarningTriangle(size = 30.dp)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Durchfahrtshöhe $height m in ${formatDistance(distance)}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                    maxLines = 1,
                )
                Text(
                    text = restriction.name ?: "Niedrigere Durchfahrt als Fahrzeughöhe · OpenStreetMap",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun StatItem(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = AppText,
) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = valueColor,
            maxLines = 1,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = AppTextMuted,
            maxLines = 1,
        )
    }
}

@Composable
private fun RoutingCard(state: UiState) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppSurface,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 3.dp,
                color = AppPrimary,
            )
            Spacer(Modifier.width(14.dp))
            Column {
                Text(
                    text = "Route wird berechnet …",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppText,
                )
                Text(
                    text = state.destination?.name ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ErrorCard(
    message: String,
    onRetry: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = AppSurface,
        shadowElevation = 10.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                WarningTriangle(size = 26.dp)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Keine Route",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted,
            )
            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = onRetry,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Erneut versuchen")
                }
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Abbrechen")
                }
            }
        }
    }
}

@Composable
private fun WarningPill(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = AppSecondary.copy(alpha = 0.18f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = AppSecondary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun ArrivalOverlay(destinationName: String?, onStop: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.5f))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = {},
            ),
        contentAlignment = Alignment.Center,
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = AppSurface,
            shadowElevation = 16.dp,
            modifier = Modifier
                .padding(28.dp)
                .widthIn(max = 420.dp),
        ) {
            Column(
                modifier = Modifier.padding(28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = AppPrimary,
                    modifier = Modifier.size(64.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Ziel erreicht",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = AppText,
                )
                if (!destinationName.isNullOrBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = destinationName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppTextMuted,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(22.dp))
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Text("Navigation beenden")
                }
            }
        }
    }
}

/** Ab dieser Breite gelten schwebende Karten als Grossbild (Tablet/Querformat). */
private val LARGE_SCREEN_MIN_WIDTH = 600.dp

/** Maximale Breite der schwebenden Karten auf grossen Bildschirmen. */
private val PANEL_MAX_WIDTH = 460.dp

/**
 * Unter dieser Hoehe (typisch Querformat auf dem Handy) wird das Layout
 * kompakter: kleinere Karten-Abstaende und scrollbare Bedienkarten.
 */
private val COMPACT_HEIGHT_MIN = 520.dp

/** Ab dieser Entfernung zum Manoever wird die Spurführung eingeblendet. */
private const val LANE_GUIDE_DISTANCE_M = 800.0

/** Farbe des generierten Autobahn-Schilds. */
private val AutobahnBlue = Color(0xFF1A4FA0)

/** Farbe des generierten Bundes-/Land-/Kreisstrassen-Schilds (StVO-Gelb). */
private val BundesYellow = Color(0xFFF2C200)

/** Farbe des generierten Europastrassen-Schilds (StVO-Gruen). */
private val EuropaGreen = Color(0xFF00713C)

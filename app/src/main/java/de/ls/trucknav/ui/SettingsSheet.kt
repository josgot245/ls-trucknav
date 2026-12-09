package de.ls.trucknav.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import de.ls.trucknav.data.MapStyleMode
import de.ls.trucknav.data.TruckProfile
import de.ls.trucknav.data.VehicleMode
import de.ls.trucknav.BuildConfig
import de.ls.trucknav.ui.theme.AppDanger
import de.ls.trucknav.ui.theme.AppPrimary
import de.ls.trucknav.ui.theme.AppSurface
import de.ls.trucknav.ui.theme.AppSurfaceVariant
import de.ls.trucknav.ui.theme.AppText
import de.ls.trucknav.ui.theme.AppTextMuted
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    state: UiState,
    onSave: (TruckProfile, AppOptions) -> Unit,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var vehicleMode by remember { mutableStateOf(state.vehicleMode) }
    var height by remember { mutableStateOf(formatNumber(state.profile.height)) }
    var width by remember { mutableStateOf(formatNumber(state.profile.width)) }
    var length by remember { mutableStateOf(formatNumber(state.profile.length)) }
    var weight by remember { mutableStateOf(formatNumber(state.profile.weight)) }
    var axleLoad by remember { mutableStateOf(formatNumber(state.profile.axleLoad)) }
    var axles by remember { mutableStateOf(state.profile.axles.toString()) }
    var hazmat by remember { mutableStateOf(state.profile.hazmat) }
    var avoidTolls by remember { mutableStateOf(state.profile.avoidTolls) }
    var avoidHighways by remember { mutableStateOf(state.profile.avoidHighways) }
    var routingUrl by remember { mutableStateOf(state.routingUrl) }
    var tomtomApiKey by remember { mutableStateOf(state.tomtomApiKey) }
    var carFallback by remember { mutableStateOf(state.carFallback) }
    var voice by remember { mutableStateOf(state.voiceEnabled) }
    var cameraWarnings by remember { mutableStateOf(state.cameraWarnings) }
    var trafficWarnings by remember { mutableStateOf(state.trafficEnabled) }
    var truckPois by remember { mutableStateOf(state.truckPoisEnabled) }
    var tankpoolPois by remember { mutableStateOf(state.tankpoolPoisEnabled) }
    var heightWarnings by remember { mutableStateOf(state.heightWarningsEnabled) }
    var mapStyleMode by remember { mutableStateOf(state.mapStyleMode) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppSurface,
        contentColor = AppText,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Fahrzeug & Einstellungen",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = AppText,
            )
            Text(
                text = "Im LKW-Modus werden die Maße und Gewichte bei der Routenberechnung berücksichtigt.",
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted,
            )

            Spacer(Modifier.height(18.dp))
            SectionTitle("Fahrzeugmodus")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VehicleMode.entries.forEach { mode ->
                    ModeChip(
                        label = vehicleModeLabel(mode),
                        selected = vehicleMode == mode,
                        onClick = { vehicleMode = mode },
                    )
                }
            }
            Text(
                text = if (vehicleMode == VehicleMode.CAR) {
                    "PKW-Modus: Routing wie ein Auto, allgemeine Tempolimits, keine Durchfahrtshöhen-Warnung."
                } else {
                    "LKW-Modus: Routing mit Fahrzeugprofil und LKW-Tempolimits."
                },
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted,
                modifier = Modifier.padding(top = 8.dp),
            )

            Spacer(Modifier.height(16.dp))
            SectionTitle("Fahrzeug")

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField("Höhe (m)", height, { height = it }, Modifier.weight(1f))
                NumberField("Breite (m)", width, { width = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField("Länge (m)", length, { length = it }, Modifier.weight(1f))
                NumberField("Gewicht (t)", weight, { weight = it }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField("Achslast (t)", axleLoad, { axleLoad = it }, Modifier.weight(1f))
                NumberField(
                    label = "Achsen",
                    value = axles,
                    onValueChange = { axles = it.filter { c -> c.isDigit() }.take(2) },
                    modifier = Modifier.weight(1f),
                    integer = true,
                )
            }

            Spacer(Modifier.height(12.dp))
            SwitchRow(
                title = "Gefahrgut",
                subtitle = "Gefahrguttransport berücksichtigen",
                checked = hazmat,
                onCheckedChange = { hazmat = it },
            )
            SwitchRow(
                title = "Maut vermeiden",
                subtitle = "Mautpflichtige Strecken umfahren",
                checked = avoidTolls,
                onCheckedChange = { avoidTolls = it },
            )
            SwitchRow(
                title = "Autobahn vermeiden",
                subtitle = "Bevorzugt über Bundes- und Landstraßen",
                checked = avoidHighways,
                onCheckedChange = { avoidHighways = it },
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = AppTextMuted.copy(alpha = 0.15f))
            Spacer(Modifier.height(16.dp))

            SectionTitle("App")
            OutlinedTextField(
                value = routingUrl,
                onValueChange = { routingUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Routing-Server") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                supportingText = {
                    Text(
                        text = "Standard: öffentlicher Valhalla-Server. Für den Dauerbetrieb eigenen Server eintragen.",
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
            )

            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = tomtomApiKey,
                onValueChange = { tomtomApiKey = it.trim() },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("TomTom-API-Key (optional)") },
                singleLine = true,
                supportingText = {
                    Text(
                        text = "Ergänzt bundesweite Verkehrsmeldungen auch auf Bundes- und Landstraßen. " +
                            "Ohne Key bleiben Autobahn GmbH und OpenStreetMap aktiv. Das kostenlose " +
                            "TomTom-Kontingent wird geschont (Abfrage höchstens alle 15 Minuten).",
                        style = MaterialTheme.typography.labelSmall,
                    )
                },
            )

            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "PKW-Route als Ausweichlösung",
                subtitle = "Wenn keine LKW-Route gefunden wird",
                checked = carFallback,
                onCheckedChange = { carFallback = it },
            )
            SwitchRow(
                title = "Sprachansagen",
                subtitle = "Fahranweisungen vorlesen",
                checked = voice,
                onCheckedChange = { voice = it },
            )
            SwitchRow(
                title = "Blitzer-Warnungen",
                subtitle = "Hinweise auf stationäre Blitzer (OpenStreetMap)",
                checked = cameraWarnings,
                onCheckedChange = { cameraWarnings = it },
            )
            SwitchRow(
                title = "Verkehrsmeldungen",
                subtitle = "Stau, Sperrungen, Baustellen – Autobahn GmbH, optional TomTom bundesweit",
                checked = trafficWarnings,
                onCheckedChange = { trafficWarnings = it },
            )
            SwitchRow(
                title = "LKW-Punkte anzeigen",
                subtitle = "Parkplätze, Raststätten, LKW-Tankstellen – inkl. offizieller Autobahn-Parkplätze",
                checked = truckPois,
                onCheckedChange = { truckPois = it },
            )
            SwitchRow(
                title = "Tankpool24-Stationen",
                subtitle = "Offizielle Tankpool24-Liste (einmalig ca. 1 MB, danach offline)",
                checked = tankpoolPois,
                onCheckedChange = { tankpoolPois = it },
            )
            SwitchRow(
                title = "Durchfahrtshöhen-Warnung",
                subtitle = "Warnung vor zu niedrigen Brücken/Unterführungen (OpenStreetMap)",
                checked = heightWarnings,
                onCheckedChange = { heightWarnings = it },
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = AppTextMuted.copy(alpha = 0.15f))
            Spacer(Modifier.height(16.dp))

            SectionTitle("Karte")
            Text(
                text = "Kartenstil",
                style = MaterialTheme.typography.bodyLarge,
                color = AppText,
            )
            Text(
                text = "Automatisch wechselt bei Sonnenauf- und -untergang am Standort.",
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MapStyleMode.entries.forEach { mode ->
                    ModeChip(
                        label = mapStyleLabel(mode),
                        selected = mapStyleMode == mode,
                        onClick = { mapStyleMode = mode },
                    )
                }
            }

            Spacer(Modifier.height(18.dp))

            Button(
                onClick = {
                    val profile = TruckProfile(
                        height = parseNumber(height, state.profile.height),
                        width = parseNumber(width, state.profile.width),
                        length = parseNumber(length, state.profile.length),
                        weight = parseNumber(weight, state.profile.weight),
                        axleLoad = parseNumber(axleLoad, state.profile.axleLoad),
                        axles = axles.toIntOrNull() ?: state.profile.axles,
                        hazmat = hazmat,
                        avoidTolls = avoidTolls,
                        avoidHighways = avoidHighways,
                    )
                    onSave(
                        profile,
                        AppOptions(
                            routingUrl = routingUrl,
                            tomtomApiKey = tomtomApiKey,
                            vehicleMode = vehicleMode,
                            carFallback = carFallback,
                            voiceEnabled = voice,
                            cameraWarnings = cameraWarnings,
                            trafficWarnings = trafficWarnings,
                            truckPois = truckPois,
                            tankpoolPois = tankpoolPois,
                            heightWarnings = heightWarnings,
                            mapStyleMode = mapStyleMode,
                        ),
                    )
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Text("Speichern", style = MaterialTheme.typography.titleMedium)
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = AppTextMuted.copy(alpha = 0.15f))
            Spacer(Modifier.height(16.dp))

            SectionTitle("Updates")
            Text(
                text = "Installierte Version: ${state.currentVersion.ifBlank { "?" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = AppText,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onCheckUpdates,
                    enabled = !state.updateChecking,
                ) {
                    if (state.updateChecking) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AppPrimary,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Prüfe …")
                    } else {
                        Text("Nach Updates suchen")
                    }
                }
                if (state.updateInfo != null) {
                    Button(
                        onClick = onInstallUpdate,
                        enabled = !state.updateDownloading,
                    ) {
                        Text(
                            if (state.updateDownloading) {
                                "Lädt …"
                            } else {
                                "Version ${state.updateInfo.version}"
                            },
                        )
                    }
                }
            }
            state.updateError?.let { error ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = error,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppDanger,
                )
            }
            state.updateMessage?.let { message ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTextMuted,
                )
            }

            Spacer(Modifier.height(14.dp))
            Text(
                text = "Testversion ${BuildConfig.VERSION_NAME} · Firmeninterne Nutzung",
                style = MaterialTheme.typography.labelSmall,
                color = AppPrimary,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Karten- und Routendaten aus OpenStreetMap (© OpenStreetMap-Mitwirkende, ODbL). " +
                    "Angaben ohne Gewähr – Beschilderung, Verkehrsregeln und tatsächliche Durchfahrtshöhen " +
                    "haben immer Vorrang. Blitzerdaten sind unvollständig und ohne Gewähr.",
                style = MaterialTheme.typography.labelSmall,
                color = AppTextMuted,
            )

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = AppPrimary,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

/**
 * Auswahl-Chip in der App-Farbwelt: aktive Option in Rot mit weisser Schrift,
 * inaktive dunkelgrau. Material3 faerbt den aktiven Chip sonst mit dem
 * gelblichen secondaryContainer, der nicht zum restlichen Rot passt.
 */
@Composable
private fun ModeChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = AppSurfaceVariant,
            labelColor = AppText,
            selectedContainerColor = AppPrimary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
        border = FilterChipDefaults.filterChipBorder(
            enabled = true,
            selected = selected,
            borderColor = AppTextMuted.copy(alpha = 0.4f),
            selectedBorderColor = AppPrimary,
        ),
    )
}

@Composable
private fun NumberField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    integer: Boolean = false,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { input ->
            val filtered = if (integer) {
                input.filter { it.isDigit() }.take(2)
            } else {
                input.filter { it.isDigit() || it == ',' || it == '.' }.take(6)
            }
            onValueChange(filtered)
        },
        modifier = modifier,
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (integer) KeyboardType.Number else KeyboardType.Decimal,
        ),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = AppText,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = AppTextMuted,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun parseNumber(text: String, fallback: Double): Double =
    text.replace(',', '.').trim().toDoubleOrNull() ?: fallback

private fun mapStyleLabel(mode: MapStyleMode): String = when (mode) {
    MapStyleMode.AUTO -> "Automatisch"
    MapStyleMode.LIGHT -> "Hell"
    MapStyleMode.DARK -> "Dunkel"
}

private fun vehicleModeLabel(mode: VehicleMode): String = when (mode) {
    VehicleMode.TRUCK -> "LKW"
    VehicleMode.CAR -> "PKW"
}

private fun formatNumber(value: Double): String {
    val formatted = String.format(Locale.GERMANY, "%.2f", value)
    return formatted.trimEnd('0').trimEnd(',')
}

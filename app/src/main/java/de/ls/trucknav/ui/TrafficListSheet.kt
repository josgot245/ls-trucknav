package de.ls.trucknav.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Traffic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.ls.trucknav.model.TrafficKind
import de.ls.trucknav.ui.theme.AppSurface
import de.ls.trucknav.ui.theme.AppText
import de.ls.trucknav.ui.theme.AppTextMuted
import de.ls.trucknav.util.formatDistance
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Fenster mit den Verkehrsmeldungen entlang der aktuellen Route. Die Liste ist
 * in Fahrtrichtung sortiert und zeigt neben der Reststrecke auch die Quelle
 * sowie den Stand der letzten Abfrage.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrafficListSheet(
    state: UiState,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = AppSurface,
        contentColor = AppText,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Traffic,
                        contentDescription = null,
                        tint = Color.White,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Verkehr auf der Route",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = AppText,
                    )
                    Text(
                        text = "Stand: ${formatTrafficTime(state.trafficFetchedAt)} · in Fahrtrichtung",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppTextMuted,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            when {
                state.route == null -> Text(
                    text = "Für die Liste wird zuerst eine Route benötigt.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTextMuted,
                    modifier = Modifier.padding(vertical = 20.dp),
                )

                state.trafficEntries.isEmpty() -> Text(
                    text = "Keine Verkehrsmeldungen auf der Route gefunden. " +
                        "Die Daten werden während der Fahrt regelmäßig aktualisiert.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppTextMuted,
                    modifier = Modifier.padding(vertical = 20.dp),
                )

                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 460.dp),
                ) {
                    items(state.trafficEntries, key = { "traffic-${it.warning.id}" }) { entry ->
                        TrafficRow(entry)
                        HorizontalDivider(color = AppTextMuted.copy(alpha = 0.12f))
                    }
                }
            }
        }
    }
}

@Composable
private fun TrafficRow(entry: TrafficEntry) {
    val warning = entry.warning
    val label = when {
        warning.blocked -> "Sperrung"
        warning.kind == TrafficKind.CLOSURE -> "Sperrung"
        warning.jam -> "Stau"
        warning.kind == TrafficKind.ROADWORKS -> "Baustelle"
        else -> "Verkehrsmeldung"
    }
    val accent = when {
        warning.blocked || warning.kind == TrafficKind.CLOSURE -> Color(0xFFE02B36)
        warning.kind == TrafficKind.ROADWORKS -> Color(0xFFFF8A3D)
        else -> Color(0xFFFFC246)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = AppText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val detail = listOfNotNull(
                warning.subtitle?.takeIf { it.isNotBlank() },
                warning.title.takeIf { it.isNotBlank() },
            ).joinToString(" · ")
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppTextMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = trafficSourceLabel(warning.source),
                style = MaterialTheme.typography.labelSmall,
                color = AppTextMuted,
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = formatDistance(entry.distanceAheadMeters),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Bold,
                color = accent,
            )
            if (warning.delayMinutes != null && warning.delayMinutes > 0) {
                Text(
                    text = "+${warning.delayMinutes} min",
                    style = MaterialTheme.typography.labelSmall,
                    color = AppTextMuted,
                )
            }
        }
    }
}

private fun formatTrafficTime(epochMillis: Long?): String {
    if (epochMillis == null) return "–"
    return SimpleDateFormat("HH:mm", Locale.GERMANY).format(Date(epochMillis))
}

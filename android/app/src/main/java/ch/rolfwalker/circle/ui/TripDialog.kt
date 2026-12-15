package ch.rolfwalker.circle.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Found
import ch.rolfwalker.circle.core.LatLon
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Place
import ch.rolfwalker.circle.core.Route
import ch.rolfwalker.circle.core.Trip
import ch.rolfwalker.circle.core.TripRequest
import ch.rolfwalker.circle.tracking.here
import java.time.Instant
import kotlinx.coroutines.launch

/**
 * Where to, who hears of it, and when to expect the person. With [routing] the destination is searched
 * and the server calculates the arrival; without it, or on request, the minutes are entered by hand.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TripDialog(
    account: Account,
    current: Trip?,
    places: List<Place>,
    others: List<Member>,
    routing: Boolean,
    onStart: (TripRequest) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf(!routing) }
    var to by remember { mutableStateOf(current?.to.orEmpty()) }
    var destination by remember {
        mutableStateOf(current?.lat?.let { lat -> current.lon?.let { LatLon(lat, it) } })
    }
    var mode by remember { mutableStateOf(current?.mode ?: "car") }
    var alert by remember { mutableIntStateOf(10) }
    var minutes by remember {
        val left = current?.let { ((Format.parse(it.eta).epochSecond - Instant.now().epochSecond) / 60).toInt() }
        mutableIntStateOf((left ?: 20).coerceIn(5, 720))
    }
    var hits by remember { mutableStateOf<List<Found>>(emptyList()) }
    var route by remember { mutableStateOf<Route?>(null) }
    var origin by remember { mutableStateOf<LatLon?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf(others.map { it.id }.toSet()) }

    LaunchedEffect(Unit) { origin = here(context)?.let { LatLon(it.lat, it.lon) } }

    fun search() {
        if (to.trim().length < 2 || busy) return
        busy = true
        problem = null
        destination = null
        scope.launch {
            runCatching { Api.searchDestination(account, to.trim(), origin) }
                .onSuccess {
                    hits = it
                    if (it.isEmpty()) problem = "Nichts gefunden."
                }
                .onFailure { problem = it.localizedMessage ?: "Server nicht erreichbar" }
            busy = false
        }
    }

    // The route is calculated as soon as a destination and the way of travelling are known.
    LaunchedEffect(destination, mode, origin, manual) {
        route = null
        val goal = destination ?: return@LaunchedEffect
        if (manual) return@LaunchedEffect
        problem = null
        runCatching { Api.previewRoute(account, goal, mode, origin) }
            .onSuccess { route = it }
            .onFailure { problem = it.localizedMessage ?: "Server nicht erreichbar" }
    }

    val ready = to.isNotBlank() && (manual || route != null) && (others.isEmpty() || chosen.isNotEmpty())
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (current == null) "Unterwegs melden" else "Unterwegs ändern") },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    to,
                    {
                        to = it.take(80)
                        destination = null
                        hits = emptyList()
                    },
                    label = { Text(if (manual) "Wohin?" else "Ziel suchen") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = if (manual) ImeAction.Done else ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { search() }),
                    trailingIcon = if (manual) null else {
                        { TextButton(enabled = !busy && to.trim().length >= 2, onClick = { search() }) { Text("Suchen") } }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                if (places.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        places.forEach { place ->
                            FilterChip(
                                selected = to.equals(place.name, ignoreCase = true),
                                onClick = {
                                    to = place.name
                                    destination = LatLon(place.lat, place.lon)
                                    hits = emptyList()
                                },
                                label = { Text(place.name) },
                            )
                        }
                    }
                }
                if (!manual) {
                    hits.forEach { hit ->
                        Column(
                            Modifier.fillMaxWidth().clickable {
                                to = hit.name.take(80)
                                destination = LatLon(hit.lat, hit.lon)
                                hits = emptyList()
                            }.padding(vertical = 4.dp),
                        ) {
                            Text(hit.name, style = MaterialTheme.typography.bodyLarge)
                            if (hit.address != hit.name) Text(hit.address, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("car" to "Auto", "bicycle" to "Velo", "pedestrian" to "Zu Fuss").forEach { (value, label) ->
                            FilterChip(selected = mode == value, onClick = { mode = value }, label = { Text(label) })
                        }
                    }
                    val found = route
                    if (found != null) {
                        val arrival = Format.time(Instant.now().plusSeconds(found.seconds.toLong()))
                        val traffic = if (found.delaySeconds >= 60) " · davon ${found.delaySeconds / 60} min Stau" else ""
                        Text(
                            "${Format.length(found.metres)} · ${duration((found.seconds + 59) / 60)} · Ankunft ca. $arrival$traffic",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text("Route © TomTom", style = MaterialTheme.typography.labelSmall)
                    } else if (destination != null && problem == null) {
                        Text("Route wird berechnet …", style = MaterialTheme.typography.bodyMedium)
                    }
                    Text("Melden, wenn die Ankunft sich verschiebt um", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(5, 10, 15, 30).forEach { m ->
                            FilterChip(selected = alert == m, onClick = { alert = m }, label = { Text("$m min") })
                        }
                    }
                } else {
                    Text("Ankunft in", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(10, 20, 30, 45, 60, 90).forEach { m ->
                            FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text(duration(m)) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(onClick = { minutes = (minutes - 5).coerceAtLeast(5) }) { Text("−5") }
                        Text(
                            "${duration(minutes)} · ca. ${Format.time(Instant.now().plusSeconds(minutes * 60L))}",
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        TextButton(onClick = { minutes = (minutes + 5).coerceAtMost(720) }) { Text("+5") }
                    }
                }
                problem?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (others.size > 1) {
                    Text("Wer erfährt es?", style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { member ->
                            FilterChip(
                                selected = member.id in chosen,
                                onClick = { chosen = if (member.id in chosen) chosen - member.id else chosen + member.id },
                                label = { Text(member.name) },
                            )
                        }
                    }
                }
                if (routing) {
                    TextButton(onClick = { manual = !manual; problem = null; hits = emptyList() }) {
                        Text(if (manual) "Route berechnen lassen" else "Minuten selbst eingeben")
                    }
                }
                if (current != null) TextButton(onClick = onEnd) { Text("Unterwegs beenden") }
            }
        },
        confirmButton = {
            TextButton(enabled = ready, onClick = {
                onStart(
                    TripRequest(
                        to = to.trim(),
                        alertMinutes = alert,
                        minutes = minutes.takeIf { manual },
                        destination = destination.takeUnless { manual },
                        from = origin.takeUnless { manual },
                        mode = mode.takeUnless { manual },
                        recipients = chosen.toList().takeIf { chosen.size < others.size },
                    ),
                )
            }) { Text(if (manual) "Melden" else "Los") }
        },
        dismissButton = { TextButton(onClick = onCancel) { Text("Abbrechen") } },
    )
}

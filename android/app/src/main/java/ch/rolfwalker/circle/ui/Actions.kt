package ch.rolfwalker.circle.ui

import androidx.compose.ui.unit.sp
import androidx.compose.material3.LocalTextStyle
import androidx.compose.foundation.text.TextAutoSize
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Place
import ch.rolfwalker.circle.core.Subscription
import ch.rolfwalker.circle.core.Trip
import ch.rolfwalker.circle.tracking.TrackingService
import ch.rolfwalker.circle.tracking.here
import java.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "Arrived safely", "on my way", SOS and pausing the own location. [onChanged] reloads the circle. */
@Composable
fun ActionRow(account: Account, pausedUntil: Long, trip: Trip?, places: List<Place>, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sos by remember { mutableStateOf(false) }
    var pausing by remember { mutableStateOf(false) }
    var travelling by remember { mutableStateOf(false) }
    val paused = pausedUntil > System.currentTimeMillis()

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun report(kind: String, done: String) {
        scope.launch {
            runCatching { Api.report(account, kind, here(context)) }
                .onSuccess { toast(done) }
                .onFailure { toast("Nicht gesendet: ${it.localizedMessage ?: "Server nicht erreichbar"}") }
        }
    }

    fun pause(minutes: Int) {
        pausing = false
        scope.launch {
            runCatching { applyPause(context, account, minutes) }
                .onSuccess { onChanged() }
                .onFailure { toast("Das hat nicht geklappt: ${it.localizedMessage}") }
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Narrow phones and large fonts: little padding, never a second line.
        val tight = PaddingValues(horizontal = 8.dp)
        FilledTonalButton(
            onClick = { report("checkin", "Alle wissen jetzt, dass du angekommen bist.") },
            modifier = Modifier.weight(1.9f),
            contentPadding = tight,
        ) { ButtonLabel("Angekommen") }
        // Filled while a trip is announced: a tap changes or ends it.
        val tripColors = if (trip != null) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors()
        Button(
            onClick = { travelling = true },
            modifier = Modifier.weight(1.5f),
            colors = tripColors,
            contentPadding = tight,
        ) { ButtonLabel("Unterwegs") }
        OutlinedButton(
            onClick = { if (paused) pause(0) else pausing = true },
            modifier = Modifier.weight(1.1f),
            contentPadding = tight,
        ) { ButtonLabel(if (paused) "Weiter" else "Pause") }
        Button(
            onClick = { sos = true },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            // As wide as its label, so "SOS" can never be broken apart; the others share the rest.
            contentPadding = PaddingValues(horizontal = 18.dp),
        ) { Text("SOS", fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false) }
    }

    if (sos) {
        SosDialog(onCancel = { sos = false }) {
            sos = false
            report("sos", "SOS wurde an deinen Kreis gesendet.")
        }
    }

    if (pausing) PauseDialog(onPick = ::pause, onCancel = { pausing = false })

    if (travelling) {
        TripDialog(
            current = trip,
            places = places,
            onStart = { to, minutes ->
                travelling = false
                scope.launch {
                    runCatching { Api.startTrip(account, to, minutes) }
                        .onSuccess { toast("Dein Kreis weiss jetzt, dass du unterwegs bist."); onChanged() }
                        .onFailure { toast("Nicht gesendet: ${it.localizedMessage ?: "Server nicht erreichbar"}") }
                }
            },
            onEnd = {
                travelling = false
                scope.launch {
                    runCatching { Api.endTrip(account) }
                        .onSuccess { onChanged() }
                        .onFailure { toast("Das hat nicht geklappt: ${it.localizedMessage}") }
                }
            },
            onCancel = { travelling = false },
        )
    }
}

/** "1 h 15 min" or "20 min". */
internal fun duration(minutes: Int): String =
    if (minutes < 60) "$minutes min" else "${minutes / 60} h" + (if (minutes % 60 > 0) " ${minutes % 60} min" else "")

/** Where to and how long it takes: sent to the circle, which then sees the expected arrival. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TripDialog(
    current: Trip?,
    places: List<Place>,
    onStart: (String, Int) -> Unit,
    onEnd: () -> Unit,
    onCancel: () -> Unit,
) {
    var to by remember { mutableStateOf(current?.to.orEmpty()) }
    var minutes by remember {
        val left = current?.let { ((Format.parse(it.eta).epochSecond - Instant.now().epochSecond) / 60).toInt() }
        mutableIntStateOf((left ?: 20).coerceIn(5, 720))
    }
    val arrival = remember(minutes) { Format.time(Instant.now().plusSeconds(minutes * 60L)) }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(if (current == null) "Unterwegs melden" else "Unterwegs ändern") },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    to, { to = it.take(60) },
                    label = { Text("Wohin?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (places.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        places.forEach { place ->
                            FilterChip(
                                selected = to.equals(place.name, ignoreCase = true),
                                onClick = { to = place.name },
                                label = { Text(place.name) },
                            )
                        }
                    }
                }
                Text("Ankunft in", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(10, 20, 30, 45, 60, 90).forEach { m ->
                        FilterChip(selected = minutes == m, onClick = { minutes = m }, label = { Text(duration(m)) })
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { minutes = (minutes - 5).coerceAtLeast(5) }) { Text("−5") }
                    Text(
                        "${duration(minutes)} · ca. $arrival",
                        Modifier.weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    TextButton(onClick = { minutes = (minutes + 5).coerceAtMost(720) }) { Text("+5") }
                }
                if (current != null) TextButton(onClick = onEnd) { Text("Unterwegs beenden") }
            }
        },
        confirmButton = { TextButton(enabled = to.isNotBlank(), onClick = { onStart(to.trim(), minutes) }) { Text("Melden") } },
        dismissButton = { TextButton(onClick = onCancel) { Text("Abbrechen") } },
    )
}

/** One line that shrinks before it is cut off: narrow phones with a large system font. */
@Composable
internal fun ButtonLabel(text: String) {
    val max = LocalTextStyle.current.fontSize
    Text(
        text,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Ellipsis,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = max),
    )
}

/** Starts or ends (0 minutes) a pause on the server and applies it to the location service. */
internal suspend fun applyPause(context: Context, account: Account, minutes: Int) {
    context.circle.session.pausedUntil = Format.millis(Api.pause(account, minutes))
    TrackingService.running?.refresh()
}

@Composable
internal fun PauseDialog(onPick: (Int) -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Standort pausieren") },
        text = {
            Column {
                Text("Die anderen sehen, dass du pausierst. Deine Ortung läuft danach von selbst weiter.")
                listOf("1 Stunde" to 60, "4 Stunden" to 240, "8 Stunden" to 480).forEach { (label, minutes) ->
                    TextButton(onClick = { onPick(minutes) }) { Text(label) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onCancel) { Text("Abbrechen") } },
    )
}

/** Counts down five seconds so that a tap by accident can still be taken back. */
@Composable
internal fun SosDialog(onCancel: () -> Unit, onSend: () -> Unit) {
    var seconds by remember { mutableIntStateOf(5) }
    LaunchedEffect(Unit) {
        while (seconds > 0) {
            delay(1000)
            seconds--
        }
        onSend()
    }
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("SOS in $seconds s") },
        text = { Text("Dein Kreis wird alarmiert. Es wird keine Notrufstelle angerufen.") },
        confirmButton = { TextButton(onClick = onSend) { Text("Jetzt senden") } },
        dismissButton = { Button(onClick = onCancel) { Text("Abbrechen") } },
    )
}

/** Who should this person hear about when they arrive at or leave [place]? */
@Composable
fun SubscriptionDialog(
    account: Account,
    place: Place,
    others: List<Member>,
    current: List<Subscription>,
    onClose: (saved: Boolean) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val chosen = remember {
        mutableStateMapOf<Int, Pair<Boolean, Boolean>>().apply {
            current.filter { it.placeId == place.id }.forEach { put(it.memberId, it.arrival to it.departure) }
        }
    }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { onClose(false) },
        title = { Text("Meldungen für «${place.name}»") },
        text = {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                if (others.isEmpty()) Text("Ausser dir ist noch niemand im Kreis.")
                others.forEach { member ->
                    val (arrival, departure) = chosen[member.id] ?: (false to false)
                    Text(member.name, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(arrival, { chosen[member.id] = it to departure })
                        Text("Ankunft")
                        Checkbox(departure, { chosen[member.id] = arrival to it }, Modifier.padding(start = 12.dp))
                        Text("Abfahrt")
                    }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    val watch = chosen.map { (id, v) -> Subscription(place.id, id, v.first, v.second) }
                    runCatching { Api.subscribe(account, place.id, watch) }
                        .onSuccess { onClose(true) }
                        .onFailure { error = it.localizedMessage ?: "Das hat nicht geklappt." }
                    busy = false
                }
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = { onClose(false) }) { Text("Abbrechen") } },
    )
}

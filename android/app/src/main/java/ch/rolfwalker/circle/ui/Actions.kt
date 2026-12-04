package ch.rolfwalker.circle.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Place
import ch.rolfwalker.circle.core.Subscription
import ch.rolfwalker.circle.tracking.TrackingService
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** "Arrived safely", SOS and pausing the own location. [onChanged] reloads the circle. */
@Composable
fun ActionRow(account: Account, pausedUntil: Long, onChanged: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sos by remember { mutableStateOf(false) }
    var pausing by remember { mutableStateOf(false) }
    val paused = pausedUntil > System.currentTimeMillis()

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    fun report(kind: String, done: String) {
        scope.launch {
            runCatching { Api.report(account, kind) }
                .onSuccess { toast(done) }
                .onFailure { toast("Nicht gesendet: ${it.localizedMessage ?: "Server nicht erreichbar"}") }
        }
    }

    fun pause(minutes: Int) {
        pausing = false
        scope.launch {
            runCatching { Api.pause(account, minutes) }
                .onSuccess {
                    context.circle.session.pausedUntil = Format.millis(it)
                    TrackingService.running?.refresh()
                    onChanged()
                }
                .onFailure { toast("Das hat nicht geklappt: ${it.localizedMessage}") }
        }
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilledTonalButton(onClick = { report("checkin", "Alle wissen jetzt, dass du angekommen bist.") }, Modifier.weight(1.4f)) {
            Text("Angekommen", maxLines = 1)
        }
        OutlinedButton(onClick = { if (paused) pause(0) else pausing = true }, Modifier.weight(1f)) {
            Text(if (paused) "Weiter" else "Pause", maxLines = 1)
        }
        Button(
            onClick = { sos = true },
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error,
                contentColor = MaterialTheme.colorScheme.onError,
            ),
            modifier = Modifier.weight(0.8f),
        ) { Text("SOS", fontWeight = FontWeight.Bold) }
    }

    if (sos) {
        SosDialog(onCancel = { sos = false }) {
            sos = false
            report("sos", "SOS wurde an deinen Kreis gesendet.")
        }
    }

    if (pausing) {
        AlertDialog(
            onDismissRequest = { pausing = false },
            title = { Text("Standort pausieren") },
            text = {
                Column {
                    Text("Die anderen sehen, dass du pausierst. Deine Ortung läuft danach von selbst weiter.")
                    listOf("1 Stunde" to 60, "4 Stunden" to 240, "8 Stunden" to 480).forEach { (label, minutes) ->
                        TextButton(onClick = { pause(minutes) }) { Text(label) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pausing = false }) { Text("Abbrechen") } },
        )
    }
}

/** Counts down five seconds so that a tap by accident can still be taken back. */
@Composable
private fun SosDialog(onCancel: () -> Unit, onSend: () -> Unit) {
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

package ch.rolfwalker.circle.wear

import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import ch.rolfwalker.circle.shared.WatchPaths
import ch.rolfwalker.circle.shared.WatchPerson
import ch.rolfwalker.circle.shared.distanceText
import ch.rolfwalker.circle.shared.shortAge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.load(this)
        setContent { MaterialTheme { AppScaffold { Circle() } } }
    }
}

@Composable
private fun Circle() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by Store.state.collectAsState()
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    var message by remember { mutableStateOf<String?>(null) }
    var sos by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        Store.sync(context)
        Store.ask(context, WatchPaths.REFRESH).takeIf { it != WatchPaths.OK }?.let { message = it }
    }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(15_000)
        }
    }

    fun send(action: String, done: String) {
        message = "Sende …"
        scope.launch {
            val result = Store.ask(context, action)
            message = if (result == WatchPaths.OK) done else "NICHT gesendet: $result"
            context.getSystemService(Vibrator::class.java)
                .vibrate(VibrationEffect.createOneShot(if (result == WatchPaths.OK) 150 else 800, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }

    if (sos) {
        Countdown(onCancel = { sos = false }) {
            sos = false
            send(WatchPaths.SOS, "SOS gesendet")
        }
        return
    }

    // "trip" and "pause" are small lists of their own; back returns to the main list.
    var screen by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = screen != null) { screen = null }
    val paused = (state?.pausedUntil ?: 0L) > now
    if (screen != null) {
        val choices: List<Pair<String, String>> = when (screen) {
            "trip" -> state?.places.orEmpty().map { "Nach ${it.name}" to WatchPaths.TRIP + it.id } +
                listOfNotNull(state?.trip?.let { "Unterwegs beenden" to WatchPaths.TRIP_END })
            else -> listOf("1 Stunde" to WatchPaths.PAUSE + 60, "4 Stunden" to WatchPaths.PAUSE + 240, "8 Stunden" to WatchPaths.PAUSE + 480)
        }
        val choiceList = rememberTransformingLazyColumnState()
        ScreenScaffold(scrollState = choiceList) { padding ->
            TransformingLazyColumn(state = choiceList, contentPadding = padding) {
                item { ListHeader { Text(if (screen == "trip") "Unterwegs" else "Pause") } }
                message?.let { item { Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) } }
                if (choices.isEmpty()) {
                    item { Text("Lege am Handy Favoriten an", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
                }
                items(choices, key = { it.second }) { (label, action) ->
                    FilledTonalButton(
                        onClick = { screen = null; send(action, "Erledigt") },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(label) }
                }
            }
        }
        return
    }

    val list = rememberTransformingLazyColumnState()
    val me = state?.people?.firstOrNull { it.id == state?.me }
    ScreenScaffold(scrollState = list) { padding ->
        TransformingLazyColumn(state = list, contentPadding = padding) {
            item { ListHeader { Text(state?.name ?: "Circle") } }
            message?.let { item { Text(it, Modifier.fillMaxWidth(), textAlign = TextAlign.Center) } }
            val others = state?.people.orEmpty().filter { it.id != state?.me }
            if (state == null) {
                item { Text("Öffne Circle auf dem Handy", Modifier.fillMaxWidth(), textAlign = TextAlign.Center) }
            }
            items(others, key = { it.id }) { person -> Person(person, me, now) }
            item {
                FilledTonalButton(
                    onClick = { send(WatchPaths.CHECKIN, "Alle wissen es") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Angekommen") }
            }
            item {
                FilledTonalButton(
                    onClick = { screen = "trip" },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(state?.trip?.let { "Unterwegs: $it" } ?: "Unterwegs") }
            }
            item {
                FilledTonalButton(
                    onClick = { if (paused) send(WatchPaths.PAUSE + 0, "Ortung läuft weiter") else screen = "pause" },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(if (paused) "Weiter" else "Pause") }
            }
            item {
                Button(
                    onClick = { sos = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFB3261E), contentColor = Color.White),
                ) { Text("SOS") }
            }
        }
    }
}

@Composable
private fun Person(person: WatchPerson, me: WatchPerson?, now: Long) {
    val details = listOfNotNull(
        if (person.paused) "pausiert" else distanceText(me, person),
        person.time?.let { shortAge(it, now) },
        person.battery?.let { "$it %" },
    ).joinToString(" · ")
    FilledTonalButton(
        onClick = {},
        modifier = Modifier.fillMaxWidth(),
        secondaryLabel = {
            Column {
                if (person.where.isNotEmpty()) Text(person.where, maxLines = 2)
                Text(details.ifEmpty { "noch kein Standort" })
            }
        },
    ) { Text(person.name) }
}

/** Five seconds to take back a tap by accident, like on the phone. */
@Composable
private fun Countdown(onCancel: () -> Unit, onSend: () -> Unit) {
    var seconds by remember { mutableIntStateOf(5) }
    BackHandler(onBack = onCancel)
    LaunchedEffect(Unit) {
        while (seconds > 0) {
            delay(1000)
            seconds--
        }
        onSend()
    }
    Column(
        Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text("SOS in $seconds s", style = MaterialTheme.typography.titleLarge)
        Button(onClick = onCancel, modifier = Modifier.fillMaxWidth()) { Text("Abbrechen") }
        FilledTonalButton(onClick = onSend, modifier = Modifier.fillMaxWidth()) { Text("Jetzt senden") }
    }
}

package ch.rolfwalker.circle.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import ch.rolfwalker.circle.BuildConfig
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.ApiException
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Invite
import ch.rolfwalker.circle.core.LiveMessage
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.tracking.Tracking
import java.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

@Composable
fun MapScreen(account: Account, onSetup: () -> Unit) {
    val context = LocalContext.current
    var state by remember { mutableStateOf<CircleState?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var live by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var menu by remember { mutableStateOf(false) }
    var inviting by remember { mutableStateOf(false) }
    var mapStyle by remember { mutableStateOf(MapStyle.load(context)) }
    val choose: (MapStyle) -> Unit = {
        mapStyle = it
        MapStyle.save(context, it)
    }
    // Redraws relative times.
    var tick by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    // While visible: load the circle, listen for live updates and reload every minute as a fallback.
    androidx.compose.runtime.LaunchedEffect(account) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            val messages = Channel<LiveMessage>(Channel.UNLIMITED)
            var socket: WebSocket? = null
            var alive = false
            try {
                while (true) {
                    try {
                        state = Api.circle(account)
                        error = null
                    } catch (e: ApiException) {
                        if (e.status == 401) {
                            Tracking.stop(context)
                            context.circle.queue.clear()
                            context.circle.session.clear()
                        }
                        error = e.message
                    } catch (e: java.io.IOException) {
                        error = "Server nicht erreichbar"
                    }
                    if (!alive) {
                        socket?.cancel()
                        alive = true
                        socket = Api.live(account, object : WebSocketListener() {
                            override fun onOpen(webSocket: WebSocket, response: Response) {
                                live = true
                            }

                            override fun onMessage(webSocket: WebSocket, text: String) {
                                runCatching { Api.json.decodeFromString<LiveMessage>(text) }.onSuccess { messages.trySend(it) }
                            }

                            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                                live = false
                                alive = false
                            }

                            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                                live = false
                                alive = false
                            }
                        })
                    }
                    tick++
                    withTimeoutOrNull(60_000) {
                        while (true) {
                            val message = messages.receive()
                            val position = message.position
                            // "members" means that people were added or removed: reload.
                            if (message.type != "position" || position == null) break
                            val current = state ?: break
                            if (current.members.none { it.id == message.memberId }) break
                            state = current.copy(
                                members = current.members.map {
                                    if (it.id == message.memberId) it.copy(position = position) else it
                                },
                            )
                        }
                    }
                    delay(500)
                }
            } finally {
                socket?.cancel()
                live = false
            }
        }
    }

    val members = state?.members.orEmpty()

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val wide = maxWidth >= 700.dp
        val list: @Composable (Modifier) -> Unit = { modifier ->
            Column(modifier) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(state?.name ?: "Circle", style = MaterialTheme.typography.titleLarge)
                        Text(
                            error ?: if (live) "Live" else "Aktualisiert jede Minute",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (account.role == "admin") TextButton(onClick = { inviting = true }) { Text("Einladen") }
                    TextButton(onClick = { menu = true }) { Text("Menü") }
                }
                LazyColumn {
                    items(members, key = { it.id }) { member ->
                        MemberRow(member, member.id == account.memberId, tick) {
                            focus = member.id to (focus?.second ?: 0) + 1
                        }
                    }
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                list(Modifier.width(360.dp).fillMaxHeight())
                MapWithStyles(members, focus, mapStyle, choose, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                MapWithStyles(members, focus, mapStyle, choose, Modifier.weight(3f).fillMaxWidth())
                list(Modifier.weight(2f).fillMaxWidth().padding(top = 8.dp))
            }
        }
    }

    if (menu) MenuDialog(account, onSetup = { menu = false; onSetup() }) { menu = false }
    if (inviting) InviteDialog(account) { inviting = false }
}

/** The map with a button in the corner to switch its design. */
@Composable
private fun MapWithStyles(
    members: List<Member>,
    focus: Pair<Int, Int>?,
    mapStyle: MapStyle,
    onStyle: (MapStyle) -> Unit,
    modifier: Modifier,
) {
    var open by remember { mutableStateOf(false) }
    Box(modifier.clipToBounds()) {
        CircleMap(members, focus, mapStyle, Modifier.fillMaxSize())
        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            FilledTonalButton(onClick = { open = true }) { Text("Karte") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                MapStyle.entries.forEach { style ->
                    DropdownMenuItem(
                        text = { Text(if (style == mapStyle) "✓ ${style.label}" else style.label) },
                        onClick = {
                            open = false
                            onStyle(style)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MemberRow(member: Member, me: Boolean, tick: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    val position = member.position
    val details = remember(member, tick) {
        if (position == null) {
            "Noch kein Standort"
        } else {
            listOfNotNull(
                Format.ago(Format.parse(position.time), Instant.now()),
                position.battery?.let { "Akku $it %" + if (position.charging == true) " (lädt)" else "" },
                position.speed?.takeIf { it > 1.5f }?.let { "${(it * 3.6).toInt()} km/h" },
                "± ${position.accuracy.toInt()} m",
            ).joinToString(" · ")
        }
    }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        leadingContent = {
            Box(
                Modifier.size(40.dp).background(if (isStale(member)) Color.Gray else Color(memberColor(member.id)), CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(Format.initials(member.name), color = Color.White) }
        },
        headlineContent = { Text(if (me) "${member.name} (du)" else member.name) },
        supportingContent = { Text(details) },
        trailingContent = {
            if (!me && position != null) {
                TextButton(onClick = {
                    val label = Uri.encode(member.name)
                    val uri = Uri.parse("geo:${position.lat},${position.lon}?q=${position.lat},${position.lon}($label)")
                    try {
                        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                    } catch (_: ActivityNotFoundException) {
                    }
                }) { Text("Route") }
            }
        },
    )
}

@Composable
private fun MenuDialog(account: Account, onSetup: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var confirmLeave by remember { mutableStateOf(false) }
    val last = context.circle.session.lastUpload
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(if (confirmLeave) "Wirklich abmelden?" else "Circle") },
        text = {
            if (confirmLeave) {
                Text("Die Ortung endet. Dein Verlauf bleibt auf dem Server, bis der Verwalter dich entfernt. Zum Wiederbeitreten braucht es eine neue Einladung.")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Server: ${Uri.parse(account.server).host}")
                    Text("Zuletzt übertragen: " + if (last == 0L) "noch nie" else Format.dateTime(Instant.ofEpochMilli(last)))
                    Text("Wartende Positionen: ${context.circle.queue.size()}")
                    Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    TextButton(onClick = onSetup) { Text("Einrichtung und Berechtigungen") }
                    TextButton(onClick = { confirmLeave = true }) { Text("Abmelden") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (confirmLeave) {
                    Tracking.stop(context)
                    context.circle.queue.clear()
                    context.circle.session.clear()
                }
                onClose()
            }) { Text(if (confirmLeave) "Abmelden" else "Schliessen") }
        },
        dismissButton = { if (confirmLeave) TextButton(onClick = onClose) { Text("Abbrechen") } },
    )
}

@Composable
private fun InviteDialog(account: Account, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var admin by remember { mutableStateOf(false) }
    var invite by remember { mutableStateOf<Invite?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("Person einladen") },
        text = {
            val result = invite
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (result == null) {
                    OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true)
                    FilterChip(selected = admin, onClick = { admin = !admin }, label = { Text("Verwalter") })
                } else {
                    val bytes = Base64.decode(result.qr.substringAfter(','), Base64.DEFAULT)
                    Image(
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size).asImageBitmap(),
                        contentDescription = "QR-Code der Einladung",
                        modifier = Modifier.fillMaxWidth().background(Color.White),
                    )
                    Text("Einmal gültig bis ${Format.dateTime(Format.parse(result.expiresAt))}")
                    TextButton(onClick = {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, result.link)
                        context.startActivity(Intent.createChooser(send, "Einladung teilen"))
                    }) { Text("Link teilen") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            if (invite == null) {
                TextButton(enabled = name.isNotBlank() && !busy, onClick = {
                    busy = true
                    scope.launch {
                        runCatching { Api.invite(account, name.trim(), if (admin) "admin" else "member") }
                            .onSuccess { invite = it; error = null }
                            .onFailure { error = it.localizedMessage }
                        busy = false
                    }
                }) { Text("Erstellen") }
            } else {
                TextButton(onClick = onClose) { Text("Fertig") }
            }
        },
        dismissButton = { if (invite == null) TextButton(onClick = onClose) { Text("Abbrechen") } },
    )
}

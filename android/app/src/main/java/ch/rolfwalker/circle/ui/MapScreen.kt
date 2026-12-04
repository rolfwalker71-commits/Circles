package ch.rolfwalker.circle.ui

import android.content.ActivityNotFoundException
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.outlined.NotificationsNone
import ch.rolfwalker.circle.notify.Notifier
import ch.rolfwalker.circle.notify.Push
import ch.rolfwalker.circle.tracking.TrackingService
import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import ch.rolfwalker.circle.core.Place
import ch.rolfwalker.circle.core.placeAt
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(account: Account, onSetup: () -> Unit, onProfile: () -> Unit) {
    val context = LocalContext.current
    var state by remember { mutableStateOf<CircleState?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var live by remember { mutableStateOf(false) }
    var focus by remember { mutableStateOf<Focus?>(null) }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Place?>(null) }
    var subscribing by remember { mutableStateOf<Place?>(null) }
    // Messages from the live connection and from this screen; both trigger a reload.
    val messages = remember { Channel<LiveMessage>(Channel.UNLIMITED) }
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

    androidx.compose.runtime.LaunchedEffect(account) { Push.register(context.circle, null) }

    // While visible: load the circle, listen for live updates and reload every minute as a fallback.
    androidx.compose.runtime.LaunchedEffect(account) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var socket: WebSocket? = null
            var alive = false
            try {
                while (true) {
                    try {
                        val loaded = Api.circle(account)
                        state = loaded
                        error = null
                        // A pause may have been started or ended on another device.
                        val until = Format.millis(loaded.members.firstOrNull { it.id == loaded.me }?.pausedUntil)
                        if (until != context.circle.session.pausedUntil) {
                            context.circle.session.pausedUntil = until
                            TrackingService.running?.refresh()
                        }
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
                    Notifier.sync(context.circle)
                    tick++
                    withTimeoutOrNull(60_000) {
                        while (true) {
                            val message = messages.receive()
                            if (message.type == "events") {
                                Notifier.sync(context.circle)
                                continue
                            }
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
    val places = state?.places.orEmpty()

    editing?.let { place ->
        PlaceEditor(account, place, mapStyle) { saved ->
            editing = null
            if (saved) messages.trySend(LiveMessage("places"))
        }
        return
    }

    val show: (Double, Double) -> Unit = { lat, lon -> focus = Focus(lat, lon, (focus?.seq ?: 0) + 1) }
    val addPlace = {
        // Start where this person is, otherwise in the middle of Switzerland.
        val here = members.firstOrNull { it.id == account.memberId }?.position
        editing = Place(name = "", icon = "home", lat = here?.lat ?: 46.8, lon = here?.lon ?: 8.2)
    }
    val panel: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SingleChoiceSegmentedButtonRow(Modifier.weight(1f)) {
                    listOf("Personen", "Favoriten").forEachIndexed { index, label ->
                        SegmentedButton(
                            selected = tab == index,
                            onClick = { tab = index },
                            shape = SegmentedButtonDefaults.itemShape(index, 2),
                        ) { Text(label) }
                    }
                }
                if (tab == 1) {
                    FilledTonalIconButton(onClick = addPlace) { Icon(Icons.Default.Add, "Favorit hinzufügen") }
                } else if (account.role == "admin") {
                    FilledTonalIconButton(onClick = { inviting = true }) { Icon(Icons.Default.PersonAdd, "Person einladen") }
                }
            }
            LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(vertical = 8.dp)) {
                if (tab == 0) {
                    item {
                        val until = Format.millis(members.firstOrNull { it.id == account.memberId }?.pausedUntil)
                        ActionRow(account, until) { messages.trySend(LiveMessage("members")) }
                    }
                    items(members, key = { "m${it.id}" }) { member ->
                        MemberRow(member, places, member.id == account.memberId, tick) {
                            member.position?.let { show(it.lat, it.lon) }
                        }
                    }
                } else if (places.isEmpty()) {
                    item { EmptyPlaces(addPlace) }
                } else {
                    items(places, key = { "p${it.id}" }) { place ->
                        PlaceRow(
                            place,
                            members,
                            subscribed = state?.subscriptions.orEmpty().any { it.placeId == place.id },
                            onClick = { show(place.lat, place.lon) },
                            onNotify = { subscribing = place },
                            onEdit = { editing = place },
                        )
                    }
                }
            }
        }
    }
    val status = error ?: if (live) "Live" else "Aktualisiert jede Minute"
    val mapArea: @Composable (Int, Modifier) -> Unit = { inset, modifier ->
        Box(modifier.clipToBounds()) {
            CircleMap(members, places, focus, mapStyle, inset, Modifier.fillMaxSize())
            Surface(
                Modifier.align(Alignment.TopStart).statusBarsPadding().padding(12.dp),
                shape = MaterialTheme.shapes.large,
                shadowElevation = 3.dp,
            ) {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text(state?.name ?: "Circle", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        status,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(
                Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StyleButton(mapStyle, choose)
                SmallFloatingActionButton(onClick = { menu = true }, containerColor = MaterialTheme.colorScheme.surface) {
                    Icon(Icons.Default.Settings, "Einstellungen")
                }
            }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 700.dp) {
            Row(Modifier.fillMaxSize()) {
                Surface(Modifier.width(380.dp).fillMaxHeight()) { panel(Modifier.safeDrawingPadding().padding(top = 8.dp)) }
                mapArea(0, Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            val height = maxHeight
            val peek = height * 0.38f
            val inset = with(LocalDensity.current) { peek.roundToPx() }
            BottomSheetScaffold(
                sheetPeekHeight = peek,
                sheetContent = { panel(Modifier.fillMaxWidth().heightIn(max = height * 0.8f).navigationBarsPadding()) },
                sheetContainerColor = MaterialTheme.colorScheme.surface,
                sheetShadowElevation = 8.dp,
            ) { mapArea(inset, Modifier.fillMaxSize()) }
        }
    }

    subscribing?.let { place ->
        SubscriptionDialog(account, place, members.filter { it.id != account.memberId }, state?.subscriptions.orEmpty()) { saved ->
            subscribing = null
            if (saved) messages.trySend(LiveMessage("places"))
        }
    }
    if (menu) MenuDialog(account, onSetup = { menu = false; onSetup() }, onProfile = { menu = false; onProfile() }) { menu = false }
    if (inviting) InviteDialog(account) { inviting = false }
}

@Composable
private fun StyleButton(current: MapStyle, onStyle: (MapStyle) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        SmallFloatingActionButton(onClick = { open = true }, containerColor = MaterialTheme.colorScheme.surface) {
            Icon(Icons.Default.Layers, "Kartenstil")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MapStyle.entries.forEach { style ->
                DropdownMenuItem(
                    text = { Text(style.label) },
                    trailingIcon = { if (style == current) Icon(Icons.Default.Check, "ausgewählt") },
                    onClick = {
                        open = false
                        onStyle(style)
                    },
                )
            }
        }
    }
}

private val transparentRow
    @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun MemberRow(member: Member, places: List<Place>, me: Boolean, tick: Int, onClick: () -> Unit) {
    val context = LocalContext.current
    val position = member.position
    val (headline, details) = remember(member, places, tick) {
        val paused = Format.millis(member.pausedUntil).takeIf { it > System.currentTimeMillis() }
        if (paused != null) {
            "Pausiert bis ${Format.clock(Instant.ofEpochMilli(paused))}" to
                position?.let { "Letzter Standort ${Format.ago(Format.parse(it.time), Instant.now())}" }
        } else if (position == null) {
            "Noch kein Standort" to null
        } else {
            val at = placeAt(position, places)?.name
            val moving = position.speed?.takeIf { it > 1.5f }?.let { "Unterwegs, ${(it * 3.6).toInt()} km/h" }
            val ago = Format.ago(Format.parse(position.time), Instant.now())
            listOfNotNull(at ?: moving, ago).joinToString(" · ") to listOfNotNull(
                position.battery?.let { "Akku $it %" + if (position.charging == true) ", lädt" else "" },
                "± ${position.accuracy.toInt()} m",
            ).joinToString(" · ")
        }
    }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = transparentRow,
        leadingContent = { PersonBadge(member) },
        headlineContent = { Text(if (me) "${member.name} (du)" else member.name, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Column {
                Text(headline, color = MaterialTheme.colorScheme.onSurface)
                details?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        },
        trailingContent = {
            if (!me && position != null) {
                FilledTonalIconButton(onClick = { navigate(context, position.lat, position.lon, member.name) }) {
                    Icon(Icons.Default.Directions, "Route zu ${member.name}")
                }
            }
        },
    )
}

/** Hands the destination to the navigation or map app of the phone. */
private fun navigate(context: Context, lat: Double, lon: Double, label: String) {
    val uri = Uri.parse("geo:$lat,$lon?q=$lat,$lon(${Uri.encode(label)})")
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
    } catch (_: ActivityNotFoundException) {
    }
}

@Composable
private fun PlaceRow(
    place: Place,
    members: List<Member>,
    subscribed: Boolean,
    onClick: () -> Unit,
    onNotify: () -> Unit,
    onEdit: () -> Unit,
) {
    val context = LocalContext.current
    val there = members.filter { m -> m.position?.let { placeAt(it, listOf(place)) } != null }
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = transparentRow,
        leadingContent = {
            Box(Modifier.size(48.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(painterResource(placeIcon(place.icon)), null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        },
        headlineContent = { Text(place.name, fontWeight = FontWeight.SemiBold) },
        supportingContent = {
            Text(if (there.isEmpty()) "Niemand dort" else "Dort: " + there.joinToString { it.name })
        },
        trailingContent = {
            Row {
                IconButton(onClick = onNotify) {
                    Icon(
                        if (subscribed) Icons.Default.Notifications else Icons.Outlined.NotificationsNone,
                        "Meldungen für ${place.name}",
                        tint = if (subscribed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = { navigate(context, place.lat, place.lon, place.name) }) {
                    Icon(Icons.Default.Directions, "Route nach ${place.name}")
                }
                IconButton(onClick = onEdit) { Icon(Icons.Default.Edit, "${place.name} bearbeiten") }
            }
        },
    )
}

@Composable
private fun EmptyPlaces(onAdd: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Speichere Zuhause oder die Arbeit, dann siehst du, wer dort ist.")
        Button(onClick = onAdd) { Text("Ersten Favoriten anlegen") }
    }
}

@Composable
private fun MenuDialog(account: Account, onSetup: () -> Unit, onProfile: () -> Unit, onClose: () -> Unit) {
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
                    Text(if (Push.available(context)) "Meldungen: sofort (Push)" else "Meldungen: verzögert, Push nicht eingerichtet")
                    Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    TextButton(onClick = onProfile) { Text("Mein Bild ändern") }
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

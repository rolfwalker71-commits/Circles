@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ch.rolfwalker.circle.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material3.FilledTonalIconButton
import ch.rolfwalker.circle.core.Trip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.core.Fact
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Segment
import ch.rolfwalker.circle.core.personFacts
import ch.rolfwalker.circle.core.personLines
import ch.rolfwalker.circle.widget.Addresses
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Everybody in the circle as compact cards, below the card of the chosen person: who is where at a glance.
 * A tap chooses the person, the map follows.
 */
@Composable
fun PeopleList(account: Account, members: List<Member>, state: CircleState, me: Int, selected: Int, tick: Int, onSelect: (Int) -> Unit) {
    val self = state.members.firstOrNull { it.id == me }
    val context = LocalContext.current
    // The closed sheet reaches a little below the card: keep the list out of that strip.
    val gap = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 16.dp
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Spacer(Modifier.height(gap))
        Text(
            "Alle im Kreis",
            Modifier.padding(start = 4.dp, top = 8.dp),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
        )
        members.forEachIndexed { index, member ->
            // The street is known for people whose card was shown before; the others get it once they are chosen.
            val lines = remember(member, state.places, tick) {
                personLines(member, state.places, self, member.position?.let { Addresses.of(context, it) })
            }
            val chosen = index == selected
            val canRoute = member.id != me && member.position != null
            val canRemove = account.role == "admin" && member.id != me
            val haptic = LocalHapticFeedback.current
            PersonMenuHost(account, member, canRoute, canRemove) { open ->
            Surface(
                Modifier.clip(MaterialTheme.shapes.medium).combinedClickable(
                    onClick = { onSelect(index) },
                    onLongClick = if (canRoute || canRemove) ({ haptic.performHapticFeedback(HapticFeedbackType.LongPress); open() }) else null,
                    onLongClickLabel = "Mehr",
                ),
                shape = MaterialTheme.shapes.medium,
                color = if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PersonBadge(member, 40.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (member.id == me) "${member.name} (du)" else member.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            lines.headline,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        lines.street?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        member.trip?.let {
                            Text(
                                tripText(it, tick),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                    member.position?.battery?.let {
                        Text("$it %", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            }
        }
    }
}

/** A row of the people in the circle; the chosen one is marked. A tap chooses, the card below follows. */
@Composable
fun PersonStrip(members: List<Member>, selected: Int, me: Int, onSelect: (Int) -> Unit) {
    val listState = rememberLazyListState()
    LaunchedEffect(selected, members.size) {
        if (members.isNotEmpty()) listState.animateScrollToItem(selected.coerceIn(0, members.lastIndex))
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        itemsIndexed(members, key = { _, member -> member.id }) { index, member ->
            val chosen = index == selected
            val shape = RoundedCornerShape(16.dp)
            Column(
                Modifier.width(68.dp).clip(shape)
                    .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent, shape)
                    .clickable { onSelect(index) }
                    .padding(vertical = 6.dp)
                    .semantics { this.selected = chosen; role = Role.Tab },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                PersonBadge(member, 48.dp)
                Text(
                    if (member.id == me) "Du" else member.name,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/**
 * Wraps a person's card or row with the menu that opens on a long press or from the three dots: route and,
 * for administrators, removing the person (after a question).
 */
@Composable
private fun PersonMenuHost(
    account: Account,
    member: Member,
    canRoute: Boolean,
    canRemove: Boolean,
    content: @Composable (open: () -> Unit) -> Unit,
) {
    val context = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    Box {
        content { menu = true }
        // A zero-size anchor at the top right, so that the menu opens next to the three dots.
        Box(Modifier.align(Alignment.TopEnd).padding(top = 52.dp, end = 20.dp)) {
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            val position = member.position
            if (canRoute && position != null) {
                DropdownMenuItem(
                    text = { Text("Route dorthin") },
                    leadingIcon = { Icon(Icons.Default.Directions, null) },
                    onClick = {
                        menu = false
                        navigate(context, position.lat, position.lon, member.name)
                    },
                )
            }
            if (canRoute && canRemove) HorizontalDivider()
            if (canRemove) {
                DropdownMenuItem(
                    text = { Text("Entfernen", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Default.PersonRemove, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menu = false
                        confirm = true
                    },
                )
            }
        }
        }
        if (confirm) {
            RemoveDialog(account, member, { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }) { confirm = false }
        }
    }
}

/** "Unterwegs nach Zuhause · ca. 17:45", or "überfällig" once the expected time has passed. */
internal fun tripText(trip: Trip, @Suppress("UNUSED_PARAMETER") tick: Int): String {
    val eta = Format.parse(trip.eta)
    val clock = Format.time(eta)
    return "Unterwegs nach ${trip.to} · " + if (eta.isBefore(Instant.now())) "erwartet um $clock" else "ca. $clock"
}

/** The history of the last 24 hours of one person, with the moment it starts at. */
private data class Recent(val from: Instant, val segments: List<Segment>)

/** One card per person, changed by swiping. */
@Composable
fun PersonPager(
    account: Account,
    state: CircleState,
    members: List<Member>,
    pager: PagerState,
    tick: Int,
    onHistory: (Member) -> Unit,
) {
    HorizontalPager(
        state = pager,
        modifier = Modifier.fillMaxWidth(),
        key = { members.getOrNull(it)?.id ?: -it },
        verticalAlignment = Alignment.Top,
        pageSpacing = 8.dp,
    ) { page ->
        members.getOrNull(page)?.let { member ->
            PersonCard(account, state, member, current = page == pager.settledPage, tick = tick) { onHistory(member) }
        }
    }
}

@Composable
private fun PersonCard(
    account: Account,
    state: CircleState,
    member: Member,
    current: Boolean,
    tick: Int,
    onHistory: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val me = state.members.firstOrNull { it.id == account.memberId }
    val isMe = member.id == account.memberId
    var recent by remember(member.id) { mutableStateOf<Recent?>(null) }
    var historyProblem by remember(member.id) { mutableStateOf<String?>(null) }
    var resolved by remember { mutableIntStateOf(0) }

    LaunchedEffect(member.position?.lat, member.position?.lon) {
        Addresses.resolve(context, state)
        resolved++
    }
    // Only for the card in front, and again every few minutes while it stays there.
    LaunchedEffect(member.id, current) {
        if (!current) return@LaunchedEffect
        while (true) {
            val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
            val from = now.minus(24, ChronoUnit.HOURS)
            runCatching { Api.history(account, member.id, from.toString(), now.toString()) }
                .onSuccess { recent = Recent(from, it); historyProblem = null }
                .onFailure { historyProblem = it.localizedMessage }
            delay(3 * 60_000)
        }
    }

    val address = remember(member.position, resolved) { member.position?.let { Addresses.of(context, it) } }
    val lines = remember(member, state.places, address, tick) { personLines(member, state.places, me, address) }
    val facts = remember(member, state.places, recent, tick / 60) {
        personFacts(
            member, state.places, me, recent?.segments, recent?.from ?: Instant.EPOCH,
        )
    }
    val position = member.position
    val paused = member.pausedUntil?.let(Format::parse)?.isAfter(Instant.now()) == true

    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    val shown = facts.associate { it.label to it.value }
    val headline = shown["Dort seit"]?.takeIf { !paused }?.let { "${lines.headline} · seit $it" } ?: lines.headline
    val canRoute = !isMe && position != null && !paused
    val canRemove = account.role == "admin" && !isMe
    val haptic = LocalHapticFeedback.current

    PersonMenuHost(account, member, canRoute, canRemove) { open ->
        Surface(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(MaterialTheme.shapes.large).pointerInput(canRoute, canRemove) {
                detectTapGestures(onLongPress = {
                    if (canRoute || canRemove) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        open()
                    }
                })
            },
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PersonBadge(member, 52.dp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (isMe) "${member.name} (du)" else member.name,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(headline, style = MaterialTheme.typography.bodyMedium)
                        lines.street?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    if (canRoute || canRemove) {
                        IconButton(onClick = open, Modifier.size(40.dp)) { Icon(Icons.Default.MoreVert, "Mehr") }
                    }
                }
                member.trip?.let { TripBanner(it, tick) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (position != null && !paused) {
                        Chip { FreshnessLine(Format.parse(position.time), tick) }
                    } else if (paused) {
                        Chip { Text(lines.status, style = MaterialTheme.typography.bodySmall) }
                    }
                    shown["Akku"]?.let { Chip { ChipText(Icons.Default.BatteryStd, it) } }
                    shown["Von dir entfernt"]?.let { Chip { ChipText(Icons.Default.Place, it) } }
                    shown["Tempo"]?.let { Chip { ChipText(Icons.Default.Speed, it) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!isMe) {
                        Button(
                            onClick = {
                                scope.launch {
                                    runCatching { Api.locate(account, member.id) }
                                        .onSuccess {
                                            toast(
                                                if (it > 0) "Angefragt. Die Position von ${member.name} kommt gleich."
                                                else "Das Handy von ${member.name} lässt sich gerade nicht wecken.",
                                            )
                                        }
                                        .onFailure { toast(it.localizedMessage ?: "Server nicht erreichbar") }
                                }
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Default.MyLocation, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Orten")
                        }
                    }
                    FilledTonalButton(onClick = onHistory, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Timeline, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Verlauf")
                    }
                }
                historyProblem?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** A small rounded tag for one fact about a person. */
@Composable
private fun Chip(content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Box(Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) { content() }
    }
}

@Composable
private fun ChipText(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Icon(icon, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

/** Asks before a person is removed; the server then ends tracking and deletes devices and history. */
@Composable
private fun RemoveDialog(account: Account, member: Member, toast: (String) -> Unit, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        title = { Text("${member.name} entfernen?") },
        text = {
            Text("Die Ortung von ${member.name} endet sofort. Geräte, Verlauf und Standorte werden auf dem Server gelöscht. Zum Wiederbeitreten braucht es eine neue Einladung. Das lässt sich nicht rückgängig machen.")
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                onClose()
                scope.launch {
                    runCatching { Api.removeMember(account, member.id) }
                        .onSuccess { toast("${member.name} wurde entfernt.") }
                        .onFailure { toast(it.localizedMessage ?: "Server nicht erreichbar") }
                }
            }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Abbrechen") } },
    )
}

/** " · 12 km · 5 min Stau" for a routed trip. */
private fun tripDetails(trip: Trip): String =
    listOfNotNull(
        trip.metres?.let { Format.length(it) },
        trip.delaySeconds?.takeIf { it >= 60 }?.let { "${it / 60} min Stau" },
    ).joinToString("") { " · $it" }

/** "Unterwegs nach Zuhause · ca. 17:45" as a coloured strip. */
@Composable
private fun TripBanner(trip: Trip, tick: Int) {
    Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Default.DirectionsCar, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(
                tripText(trip, tick) + tripDetails(trip),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
            )
        }
    }
}

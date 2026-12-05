package ch.rolfwalker.circle.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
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
 * All people as small pictures: who is there, and who the card below shows. The favourites and the
 * invitation sit at the end of the same row, so that no row of tabs takes room from the map.
 */
@Composable
fun PeopleStrip(
    members: List<Member>,
    pager: PagerState,
    me: Int,
    places: Boolean,
    onSelect: (Int) -> Unit,
    onPlaces: () -> Unit,
    onInvite: (() -> Unit)?,
) {
    val list = rememberLazyListState()
    LaunchedEffect(pager.currentPage) {
        // Keep the chosen person in view in large circles.
        val visible = list.layoutInfo.visibleItemsInfo
        if (visible.isNotEmpty() && visible.none { it.index == pager.currentPage }) list.animateScrollToItem(pager.currentPage)
    }
    LazyRow(
        state = list,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(members, key = { _, m -> m.id }) { index, member ->
            StripItem(if (member.id == me) "Du" else member.name, !places && index == pager.currentPage, { onSelect(index) }) {
                PersonBadge(member, 40.dp)
            }
        }
        item { StripItem("Orte", places, onPlaces) { StripIcon(Icons.Default.Star) } }
        if (onInvite != null) item { StripItem("Einladen", false, onInvite) { StripIcon(Icons.Default.PersonAdd) } }
    }
}

@Composable
private fun StripIcon(icon: ImageVector) {
    Box(
        Modifier.size(40.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null) }
}

@Composable
private fun StripItem(label: String, chosen: Boolean, onClick: () -> Unit, picture: @Composable () -> Unit) {
    Column(
        Modifier
            .width(60.dp)
            .clip(MaterialTheme.shapes.small)
            .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else Color.Transparent)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = chosen }
            .padding(vertical = 3.dp, horizontal = 1.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        picture()
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (chosen) FontWeight.Bold else FontWeight.Normal,
            color = if (chosen) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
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
    // Said in the freshness line or in the headline already, so not once more as a chip.
    val chips = facts.filterNot {
        it.label == "Genauigkeit" || it.label == "Letzte Meldung" || (it.label == "Tempo" && "km/h" in lines.headline)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (isMe) "${member.name} (du)" else member.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(lines.headline, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                lines.street?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (!isMe && position != null && !paused) {
                CardAction(Icons.Default.Directions, "Route") { navigate(context, position.lat, position.lon, member.name) }
            }
            CardAction(Icons.Default.Timeline, "Verlauf", onHistory)
            if (!isMe) {
                CardAction(Icons.Default.MyLocation, "Orten") {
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
                }
            }
        }

        if (position != null && !paused) {
            // Age, time of the report and accuracy in one line.
            FreshnessLine(
                Format.parse(position.time), tick,
                listOfNotNull(shown["Letzte Meldung"], shown["Genauigkeit"]).joinToString(" · "),
            )
        } else if (paused) {
            Text(lines.status, style = MaterialTheme.typography.bodySmall)
        }
        FactChips(chips)
        historyProblem?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** An icon with a small word below: three of them fit beside the address. */
@Composable
private fun CardAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier
            .clip(MaterialTheme.shapes.small)
            .clickable(role = Role.Button, onClick = onClick)
            .widthIn(min = 48.dp)
            .padding(horizontal = 2.dp, vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(36.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer) }
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** The details as small chips that wrap into as few lines as possible. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FactChips(facts: List<Fact>) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        facts.forEach { fact ->
            Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                val label = MaterialTheme.colorScheme.onSurfaceVariant
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = label)) { append("${fact.label} ") }
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(fact.value) }
                    },
                    Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

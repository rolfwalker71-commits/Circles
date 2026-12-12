package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.PersonLines
import ch.rolfwalker.circle.core.personLines
import ch.rolfwalker.circle.ui.MainActivity
import ch.rolfwalker.circle.ui.tripText

/** One chosen person; the choice is stored per widget. */
class PersonWidget : GlanceAppWidget() {
    // Wide and square widgets are laid out differently.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent { Content(context) }
    }

    @Composable
    private fun Content(context: Context) {
        val snapshot by Widgets.snapshot.collectAsState()
        val chosen = currentState<Preferences>()[member]
        WidgetFrame(12) {
            val circle = snapshot.circle
            val person = circle?.members?.firstOrNull { it.id == chosen }
            if (!snapshot.loggedIn) {
                Notice(context, "Nicht angemeldet")
            } else if (circle == null || person == null) {
                Notice(context, "Keine Person gewählt")
            } else {
                val me = circle.members.firstOrNull { it.id == circle.me }
                val lines = personLines(person, circle.places, me, snapshot.addresses[person.id])
                val size = LocalSize.current
                Column(
                    GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (size.width >= 230.dp) Wide(context, person, lines, size) else Square(context, person, lines, size)
                }
            }
        }
    }

    @Composable
    private fun Wide(context: Context, person: Member, lines: PersonLines, size: DpSize) {
        val trip = person.trip
        // The picture takes what the trip strip leaves over.
        val avatar = min(88.dp, max(48.dp, size.height - 24.dp - if (trip != null) 40.dp else 0.dp))
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WidgetAvatar(context, person, lines, avatar)
            Column(GlanceModifier.defaultWeight().padding(start = 12.dp)) {
                Line(person.name, 18, strong = true)
                Line(lines.headline, 13, strong = true)
                if (size.height >= 120.dp) lines.street?.let { Line(it, quiet = true) }
                lines.battery?.let { BatteryLine("Akku $it", lines.batteryLow) }
                StatusLine(listOfNotNull(lines.status, lines.distance).joinToString(" · "), lines.freshness)
            }
        }
        if (trip != null) {
            Spacer(GlanceModifier.height(8.dp))
            TripChip(tripText(trip, 0))
        }
    }

    @Composable
    private fun Square(context: Context, person: Member, lines: PersonLines, size: DpSize) {
        val trip = person.trip
        Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            // The picture takes what the text below leaves over.
            androidx.glance.layout.Box(GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                WidgetAvatar(context, person, lines, min(88.dp, max(44.dp, min(size.height - 70.dp, size.width - 24.dp))))
            }
            Line(person.name + (lines.battery?.let { " · $it" } ?: ""), 14, strong = true)
            Line(lines.headline, 12)
            if (trip != null) {
                Spacer(GlanceModifier.height(4.dp))
                TripChip("Unterwegs · " + Format.time(Format.parse(trip.eta)))
            } else {
                StatusLine(listOfNotNull(lines.status.substringAfter("· ", lines.status), lines.distance).joinToString(" · "), lines.freshness, 11)
            }
        }
    }

    companion object {
        val member = intPreferencesKey("member")
    }
}

class PersonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PersonWidget()
}

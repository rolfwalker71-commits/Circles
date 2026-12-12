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
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.PersonLines
import ch.rolfwalker.circle.core.personLines
import ch.rolfwalker.circle.ui.MainActivity
import ch.rolfwalker.circle.ui.tripText

/**
 * One chosen person on a wide strip, one or two rows high: as much about them as fits. The choice is stored
 * per widget under the same key as the square one.
 */
class PersonWideWidget : GlanceAppWidget() {
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent { Content(context) }
    }

    @Composable
    private fun Content(context: Context) {
        val snapshot by Widgets.snapshot.collectAsState()
        val chosen = currentState<Preferences>()[PersonWidget.member]
        WidgetFrame(10) {
            val circle = snapshot.circle
            val person = circle?.members?.firstOrNull { it.id == chosen }
            if (!snapshot.loggedIn) {
                Notice(context, "Nicht angemeldet")
            } else if (circle == null || person == null) {
                Notice(context, "Keine Person gewählt")
            } else {
                val me = circle.members.firstOrNull { it.id == circle.me }
                val lines = personLines(person, circle.places, me, snapshot.addresses[person.id])
                Column(
                    GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Strip(context, person, lines, LocalSize.current)
                }
            }
        }
    }

    @Composable
    private fun Strip(context: Context, person: Member, lines: PersonLines, size: DpSize) {
        val trip = person.trip
        val tall = size.height >= 90.dp
        // The trip gets a strip of its own only if there is room for it.
        val roomy = size.height >= 125.dp
        val avatar = min(if (tall) 84.dp else 56.dp, max(44.dp, size.height - 32.dp))
        val place = listOfNotNull(lines.headline.takeIf { it.isNotBlank() }, lines.street).joinToString(" · ")
        val freshness = listOfNotNull(lines.status, lines.distance).joinToString(" · ")
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WidgetAvatar(context, person, lines, avatar)
            Column(GlanceModifier.defaultWeight().padding(start = 10.dp)) {
                Line(person.name, if (tall) 18 else 16, strong = true)
                if (tall) {
                    Line(lines.headline, 13, strong = true)
                    if (trip != null && !roomy) TripLine(tripShort(trip)) else lines.street?.let { Line(it, 12, quiet = true) }
                    StatusLine(freshness, lines.freshness)
                } else {
                    Line(place, 12)
                    if (trip != null) TripLine(tripShort(trip)) else StatusLine(freshness, lines.freshness, 11)
                }
            }
            lines.battery?.let {
                Column(GlanceModifier.padding(start = 8.dp), horizontalAlignment = Alignment.End) {
                    Line(it, if (tall) 18 else 15, strong = true)
                    BatteryLine("Akku", lines.batteryLow, 11)
                }
            }
        }
        if (roomy && trip != null) {
            Spacer(GlanceModifier.height(8.dp))
            TripChip(tripText(trip, 0))
        }
    }
}

class PersonWideWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PersonWideWidget()
}

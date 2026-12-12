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
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.PersonLines
import ch.rolfwalker.circle.core.personLines
import ch.rolfwalker.circle.ui.MainActivity

/** One person on a 4 x 2 card in large type: the picture takes the full height, the text the rest of the width. */
class PersonBigWidget : GlanceAppWidget() {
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
                    Card(context, person, lines, LocalSize.current)
                }
            }
        }
    }

    @Composable
    private fun Card(context: Context, person: Member, lines: PersonLines, size: DpSize) {
        val trip = person.trip
        val avatar = min(size.width * 0.30f, max(56.dp, size.height - 28.dp))
        // Type grows with the height: a 4 x 2 card is about 150 dp, a taller one gets more.
        val big = size.height >= 150.dp
        val name = if (big) 26 else 22
        val body = if (big) 18 else 16
        val small = if (big) 15 else 13
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            WidgetAvatar(context, person, lines, avatar)
            Column(GlanceModifier.defaultWeight().padding(start = 12.dp)) {
                Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Line(person.name, name, strong = true, modifier = GlanceModifier.defaultWeight())
                    lines.battery?.let { BatteryLine(it, lines.batteryLow, body) }
                }
                Line(lines.headline, body, strong = true)
                lines.street?.let { Line(it, small, quiet = true) }
                if (trip != null) TripLine(tripShort(trip), body)
                StatusLine(listOfNotNull(lines.status, lines.distance).joinToString(" · "), lines.freshness, small - 2)
            }
        }
    }
}

class PersonBigWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PersonBigWidget()
}

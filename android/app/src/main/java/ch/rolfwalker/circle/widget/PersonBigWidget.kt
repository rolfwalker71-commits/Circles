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
                    LargePersonCard(context, person, lines, LocalSize.current)
                }
            }
        }
    }
}

/**
 * The person in large type, for two rows and, smaller only in the picture, for one. Both person widgets that
 * are wide use it, so that the type never changes between them.
 */
@Composable
internal fun LargePersonCard(context: Context, person: Member, lines: PersonLines, size: DpSize) {
    val trip = person.trip
    val tall = size.height >= 90.dp
    val avatar = min(size.width * 0.28f, max(44.dp, size.height - 28.dp))
    val status = listOfNotNull(lines.status, lines.distance).joinToString(" · ")
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        WidgetAvatar(context, person, lines, avatar)
        Column(GlanceModifier.defaultWeight().padding(start = 12.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Line(person.name, 24, strong = true, modifier = GlanceModifier.defaultWeight())
                lines.battery?.let { BatteryLine(it, lines.batteryLow, 18) }
            }
            if (tall) {
                Line(lines.headline, 18, strong = true)
                // A trip takes the place of the street where there is no room for both.
                if (trip == null || size.height >= 140.dp) lines.street?.let { Line(it, 15, quiet = true) }
                if (trip != null) TripLine(tripShort(trip), 18)
                StatusLine(status, lines.freshness, 14)
            } else if (trip != null) {
                TripLine(tripShort(trip), 18)
            } else {
                Line(lines.headline, 18, strong = true)
            }
        }
    }
}

class PersonBigWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PersonBigWidget()
}

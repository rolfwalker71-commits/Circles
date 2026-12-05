package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import androidx.glance.LocalSize
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.PersonLines
import ch.rolfwalker.circle.core.personLines
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import ch.rolfwalker.circle.ui.MainActivity

/** One chosen person on their surroundings; the choice is stored per widget. */
class PersonWidget : GlanceAppWidget() {
    // Wide and square widgets are laid out differently.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        coroutineScope {
            launch { Widgets.snapshot.value.circle?.let { Widgets.updateMaps(context, it) } }
            provideContent { Content(context) }
        }
    }

    @Composable
    private fun Content(context: Context) {
        val snapshot by Widgets.snapshot.collectAsState()
        val chosen = currentState<Preferences>()[member]
        WidgetFrame(0) {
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
                Box(GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>())) {
                    PersonBackground(context, person.id, snapshot.picture, GlanceModifier.fillMaxSize().cornerRadius(24.dp))
                    if (size.width >= 230.dp) Wide(context, person, lines, size) else Square(context, person, lines, size)
                }
            }
        }
    }

    @Composable
    private fun Wide(context: Context, person: Member, lines: PersonLines, size: DpSize) {
        Row(GlanceModifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            WidgetAvatar(context, person, lines, min(112.dp, max(64.dp, min(size.height - 24.dp, size.width * 0.36f))))
            Box(GlanceModifier.defaultWeight().padding(start = 10.dp)) {
                Column(
                    GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.widget_panel))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    Line(person.name, 17, strong = true)
                    Line(lines.headline, 13, strong = true)
                    if (size.height >= 140.dp) lines.street?.let { Line(it, quiet = true) }
                    lines.distance?.let { Line("$it entfernt", quiet = true) }
                    lines.battery?.let { BatteryLine("Akku $it", lines.batteryLow) }
                    StatusLine(lines.status, lines.freshness)
                }
            }
        }
    }

    @Composable
    private fun Square(context: Context, person: Member, lines: PersonLines, size: DpSize) {
        Column(GlanceModifier.fillMaxSize().padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            // The picture takes what the text below leaves over.
            Box(GlanceModifier.defaultWeight().fillMaxWidth(), contentAlignment = Alignment.Center) {
                WidgetAvatar(context, person, lines, min(104.dp, max(48.dp, min(size.height - 88.dp, size.width - 24.dp))))
            }
            Column(
                GlanceModifier.fillMaxWidth().background(ImageProvider(R.drawable.widget_panel))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Line(person.name + (lines.battery?.let { " · $it" } ?: ""), 13, strong = true)
                Line(lines.headline, 11)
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

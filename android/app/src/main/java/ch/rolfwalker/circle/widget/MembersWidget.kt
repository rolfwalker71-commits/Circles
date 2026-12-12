package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Box
import ch.rolfwalker.circle.core.personLines
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.ui.MainActivity
import java.time.Instant

/** Everybody in the circle: a large picture, the surroundings behind, and what is known. */
class MembersWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent { Content(context) }
    }

    @Composable
    private fun Content(context: Context) {
        val snapshot by Widgets.snapshot.collectAsState()
        WidgetFrame(8) {
            val circle = snapshot.circle
            if (!snapshot.loggedIn) {
                Notice(context, "Nicht angemeldet")
            } else if (circle == null) {
                Notice(context, "Tippe, um Circle zu öffnen")
            } else {
                val open = actionStartActivity<MainActivity>()
                val me = circle.members.firstOrNull { it.id == circle.me }
                Column(GlanceModifier.fillMaxSize()) {
                    Row(
                        GlanceModifier.fillMaxWidth().padding(start = 8.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(GlanceModifier.defaultWeight().clickable(open), verticalAlignment = Alignment.CenterVertically) {
                            Line(circle.name, 14, strong = true)
                            Line("  Stand ${Format.clock(Instant.ofEpochMilli(snapshot.at))}", 11, quiet = true)
                        }
                        Image(
                            ImageProvider(R.drawable.ic_refresh),
                            contentDescription = "Aktualisieren",
                            colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                            modifier = GlanceModifier.size(32.dp).padding(4.dp).clickable(actionRunCallback<RefreshAction>()),
                        )
                    }
                    LazyColumn(GlanceModifier.fillMaxSize()) {
                        items(circle.members, itemId = { it.id.toLong() }) { member ->
                            val lines = personLines(member, circle.places, me, snapshot.addresses[member.id])
                            // The outer box is the gap between two persons.
                            Box(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                                Row(
                                    GlanceModifier.fillMaxWidth().cornerRadius(20.dp)
                                        .background(GlanceTheme.colors.secondaryContainer)
                                        .padding(horizontal = 10.dp, vertical = 8.dp).clickable(open),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    WidgetAvatar(context, member, lines, 44.dp)
                                    Column(GlanceModifier.defaultWeight().padding(start = 10.dp)) {
                                        Line(member.name, 14, strong = true)
                                        Line(listOfNotNull(lines.headline, lines.street).joinToString(" · "), 12, quiet = true)
                                        member.trip?.let { TripLine(tripShort(it)) }
                                    }
                                    lines.battery?.let { BatteryLine(it, lines.batteryLow) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

class MembersWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MembersWidget()
}

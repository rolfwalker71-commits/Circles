package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.memberStatus
import ch.rolfwalker.circle.ui.MainActivity
import ch.rolfwalker.circle.ui.personMarker
import java.time.Instant

/** Everybody in the circle with place, time and battery. */
class MembersWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent {
            val snapshot by Widgets.snapshot.collectAsState()
            WidgetFrame {
                val circle = snapshot.circle
                if (!snapshot.loggedIn) {
                    Notice(context, "Nicht angemeldet")
                } else if (circle == null) {
                    Notice(context, "Tippe, um Circle zu öffnen")
                } else {
                    val open = actionStartActivity<MainActivity>()
                    Column(GlanceModifier.fillMaxSize()) {
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(GlanceModifier.defaultWeight().clickable(open)) {
                                Text(
                                    circle.name,
                                    style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 15.sp, fontWeight = FontWeight.Bold),
                                )
                                Text(
                                    "Stand ${Format.clock(Instant.ofEpochMilli(snapshot.at))}",
                                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
                                )
                            }
                            Image(
                                ImageProvider(R.drawable.ic_refresh),
                                contentDescription = "Aktualisieren",
                                colorFilter = ColorFilter.tint(GlanceTheme.colors.primary),
                                modifier = GlanceModifier.size(36.dp).padding(6.dp).clickable(actionRunCallback<RefreshAction>()),
                            )
                        }
                        LazyColumn(GlanceModifier.fillMaxSize()) {
                            items(circle.members, itemId = { it.id.toLong() }) { member ->
                                val (headline, _) = memberStatus(member, circle.places)
                                val battery = member.position?.battery
                                Row(
                                    GlanceModifier.fillMaxWidth().padding(vertical = 4.dp).clickable(open),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Image(ImageProvider(personMarker(context, member)), null, GlanceModifier.size(38.dp))
                                    Column(GlanceModifier.defaultWeight().padding(horizontal = 8.dp)) {
                                        Text(
                                            member.name,
                                            maxLines = 1,
                                            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                                        )
                                        snapshot.addresses[member.id]?.let {
                                            Text(it, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp))
                                        }
                                        Text(headline, maxLines = 1, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                                    }
                                    if (battery != null) {
                                        Text("$battery %", style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp))
                                    }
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

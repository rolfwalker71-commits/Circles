package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.LocalSize
import androidx.glance.appwidget.SizeMode
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import ch.rolfwalker.circle.core.Format
import androidx.glance.layout.Box
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider

/** "Arrived", "on the way", pause and SOS. Each opens a small dialog, so a stray tap does not send anything at once. */
class ActionsWidget : GlanceAppWidget() {
    // One row of four buttons when wide and low, two rows when there is room.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent {
            val snapshot by Widgets.snapshot.collectAsState()
            WidgetFrame {
                val circle = snapshot.circle
                if (!snapshot.loggedIn) {
                    Notice(context, "Nicht angemeldet")
                } else {
                    val paused = snapshot.pausedUntil > System.currentTimeMillis()
                    val trip = circle?.members?.firstOrNull { it.id == circle.me }?.trip
                    val tripLabel = trip?.let { "Bis " + Format.time(Format.parse(it.eta)) } ?: "Unterwegs"
                    val tripFill = if (trip != null) GlanceTheme.colors.tertiaryContainer else GlanceTheme.colors.secondaryContainer
                    val tripText = if (trip != null) GlanceTheme.colors.onTertiaryContainer else GlanceTheme.colors.onSecondaryContainer
                    val pauseLabel = if (paused) "Weiter" else "Pause"
                    if (LocalSize.current.height >= 100.dp) {
                        Column(GlanceModifier.fillMaxSize()) {
                            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                                Button("Angekommen", QuickAction.CHECKIN, GlanceTheme.colors.secondaryContainer, GlanceTheme.colors.onSecondaryContainer, GlanceModifier.defaultWeight())
                                Spacer(GlanceModifier.width(6.dp))
                                Button(tripLabel, QuickAction.TRIP, tripFill, tripText, GlanceModifier.defaultWeight())
                            }
                            Spacer(GlanceModifier.height(6.dp))
                            Row(GlanceModifier.fillMaxWidth().defaultWeight()) {
                                Button(pauseLabel, QuickAction.PAUSE, GlanceTheme.colors.surfaceVariant, GlanceTheme.colors.onSurfaceVariant, GlanceModifier.defaultWeight())
                                Spacer(GlanceModifier.width(6.dp))
                                Button("SOS", QuickAction.SOS, GlanceTheme.colors.error, GlanceTheme.colors.onError, GlanceModifier.defaultWeight())
                            }
                        }
                    } else {
                        Row(GlanceModifier.fillMaxSize()) {
                            Button("Angekommen", QuickAction.CHECKIN, GlanceTheme.colors.secondaryContainer, GlanceTheme.colors.onSecondaryContainer, GlanceModifier.defaultWeight(), 12)
                            Spacer(GlanceModifier.width(4.dp))
                            Button(tripLabel, QuickAction.TRIP, tripFill, tripText, GlanceModifier.defaultWeight(), 12)
                            Spacer(GlanceModifier.width(4.dp))
                            Button(pauseLabel, QuickAction.PAUSE, GlanceTheme.colors.surfaceVariant, GlanceTheme.colors.onSurfaceVariant, GlanceModifier.defaultWeight(), 12)
                            Spacer(GlanceModifier.width(4.dp))
                            Button("SOS", QuickAction.SOS, GlanceTheme.colors.error, GlanceTheme.colors.onError, GlanceModifier.width(56.dp), 12)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Button(label: String, action: String, fill: ColorProvider, text: ColorProvider, modifier: GlanceModifier, size: Int = 13) {
        Box(
            modifier.fillMaxHeight().cornerRadius(20.dp).background(fill)
                .clickable(actionStartActivity<QuickActionActivity>(actionParametersOf(QuickAction.key to action))),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, maxLines = 1, style = TextStyle(color = text, fontSize = size.sp, fontWeight = FontWeight.Bold))
        }
    }
}

class ActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ActionsWidget()
}

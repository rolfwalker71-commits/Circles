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
import androidx.glance.layout.Alignment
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

/** "Arrived", pause and SOS. Each opens a small dialog, so a stray tap does not send anything at once. */
class ActionsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent {
            val snapshot by Widgets.snapshot.collectAsState()
            WidgetFrame {
                if (!snapshot.loggedIn) {
                    Notice(context, "Nicht angemeldet")
                } else {
                    val paused = snapshot.pausedUntil > System.currentTimeMillis()
                    Row(GlanceModifier.fillMaxSize()) {
                        Button("Angekommen", QuickAction.CHECKIN, GlanceTheme.colors.secondaryContainer, GlanceTheme.colors.onSecondaryContainer, GlanceModifier.defaultWeight())
                        Spacer(GlanceModifier.width(6.dp))
                        Button(if (paused) "Weiter" else "Pause", QuickAction.PAUSE, GlanceTheme.colors.surfaceVariant, GlanceTheme.colors.onSurfaceVariant, GlanceModifier.defaultWeight())
                        Spacer(GlanceModifier.width(6.dp))
                        Button("SOS", QuickAction.SOS, GlanceTheme.colors.error, GlanceTheme.colors.onError, GlanceModifier.width(72.dp))
                    }
                }
            }
        }
    }

    @Composable
    private fun Button(label: String, action: String, fill: ColorProvider, text: ColorProvider, modifier: GlanceModifier) {
        Box(
            modifier.fillMaxHeight().cornerRadius(16.dp).background(fill)
                .clickable(actionStartActivity<QuickActionActivity>(actionParametersOf(QuickAction.key to action))),
            contentAlignment = Alignment.Center,
        ) {
            Text(label, maxLines = 1, style = TextStyle(color = text, fontSize = 13.sp, fontWeight = FontWeight.Bold))
        }
    }
}

class ActionsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ActionsWidget()
}

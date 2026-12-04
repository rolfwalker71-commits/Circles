package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import ch.rolfwalker.circle.ui.MainActivity

/** Everybody on a section of the map; a tap opens the live map. */
class MapWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        Widgets.snapshot.value.circle?.let { if (MiniMap.read(context) == null) MiniMap.update(context, it) }
        provideContent {
            val snapshot by Widgets.snapshot.collectAsState()
            val picture = remember(snapshot) { MiniMap.read(context) }
            WidgetFrame {
                if (!snapshot.loggedIn) {
                    Notice(context, "Nicht angemeldet")
                } else if (picture == null) {
                    Notice(context, "Noch keine Karte")
                } else {
                    Image(
                        ImageProvider(picture),
                        contentDescription = "Karte mit allen Personen",
                        modifier = GlanceModifier.fillMaxSize().cornerRadius(16.dp).clickable(actionStartActivity<MainActivity>()),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        }
    }
}

class MapWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MapWidget()
}

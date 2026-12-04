package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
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
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import ch.rolfwalker.circle.core.memberStatus
import ch.rolfwalker.circle.ui.MainActivity
import ch.rolfwalker.circle.ui.personMarker

/** One chosen person; the choice is stored per widget. */
class PersonWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Widgets.load(context)
        provideContent {
            val snapshot by Widgets.snapshot.collectAsState()
            val chosen = currentState<Preferences>()[member]
            WidgetFrame {
                val circle = snapshot.circle
                val person = circle?.members?.firstOrNull { it.id == chosen }
                if (!snapshot.loggedIn) {
                    Notice(context, "Nicht angemeldet")
                } else if (circle == null || person == null) {
                    Notice(context, "Keine Person gewählt")
                } else {
                    val (headline, _) = memberStatus(person, circle.places)
                    Column(
                        GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Image(ImageProvider(personMarker(context, person)), null, GlanceModifier.size(56.dp))
                        Text(
                            person.name + (person.position?.battery?.let { " · $it %" } ?: ""),
                            maxLines = 1,
                            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold),
                        )
                        snapshot.addresses[person.id]?.let {
                            Text(
                                it,
                                maxLines = 2,
                                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp, textAlign = TextAlign.Center),
                            )
                        }
                        Text(
                            headline,
                            maxLines = 2,
                            style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center),
                        )
                    }
                }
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

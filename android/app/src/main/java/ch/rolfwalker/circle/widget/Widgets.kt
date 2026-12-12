package ch.rolfwalker.circle.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.appWidgetBackground
import android.os.Build
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import ch.rolfwalker.circle.CircleApp
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.ui.MainActivity
import ch.rolfwalker.circle.ui.darkColors
import ch.rolfwalker.circle.ui.lightColors
import ch.rolfwalker.circle.watch.WatchSync
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow

/** What the widgets show: the last known circle, kept on the phone so that they work offline. */
data class Snapshot(
    val loggedIn: Boolean,
    val circle: CircleState?,
    val at: Long,
    val pausedUntil: Long,
    val picture: Long = 0,
    /** Street and town by member id, as far as known. */
    val addresses: Map<Int, String> = emptyMap(),
)

object Widgets {
    val snapshot = MutableStateFlow(Snapshot(false, null, 0, 0))

    private val widgets get() = listOf(MembersWidget(), PersonWidget(), ActionsWidget(), MapWidget())

    /** True if at least one Circle widget is on a home screen. */
    suspend fun inUse(context: Context): Boolean {
        val manager = GlanceAppWidgetManager(context)
        return widgets.any { manager.getGlanceIds(it.javaClass).isNotEmpty() }
    }

    private fun read(app: CircleApp): Snapshot {
        val session = app.session
        val circle = session.circleCache?.let { runCatching { Api.json.decodeFromString<CircleState>(it) }.getOrNull() }
        val now = Instant.now()
        val addresses = circle?.members.orEmpty().mapNotNull { member ->
            // Nothing precise about somebody who pauses.
            if (member.pausedUntil?.let(Format::parse)?.isAfter(now) == true) return@mapNotNull null
            member.position?.let { Addresses.of(app, it) }?.let { member.id to it }
        }.toMap()
        return Snapshot(session.account.value != null, circle, session.circleCachedAt, session.pausedUntil, addresses = addresses)
    }

    /** Redraws every widget from what is stored on the phone. */
    suspend fun redraw(context: Context) {
        snapshot.value = read(context.circle)
        if (!snapshot.value.loggedIn) {
            MiniMap.delete(context)
            PersonMaps.delete(context)
            Addresses.clear(context)
        }
        widgets.forEach { it.updateAll(context) }
    }

    /** Remembers a freshly loaded circle and shows it. */
    suspend fun publish(context: Context, state: CircleState) {
        store(context.circle, state)
        redraw(context)
        val watch = WatchSync.connected(context)
        if (inUse(context) || watch) {
            Addresses.resolve(context, state)
            redraw(context)
        }
        if (watch) WatchSync.send(context, state)
        updateMaps(context, state)
        // Afterwards: rendering the map takes a moment, the lists should not wait for it.
        if (GlanceAppWidgetManager(context).getGlanceIds(MapWidget::class.java).isNotEmpty() && MiniMap.update(context, state)) {
            // A new time stamp makes the running widget read the new picture.
            snapshot.value = snapshot.value.copy(picture = System.currentTimeMillis())
            MapWidget().updateAll(context)
        }
    }

    /** Renders the maps behind the persons, if a widget shows them, and redraws those widgets. */
    suspend fun updateMaps(context: Context, state: CircleState) {
        val manager = GlanceAppWidgetManager(context)
        val shown = listOf(MembersWidget(), PersonWidget()).filter { manager.getGlanceIds(it.javaClass).isNotEmpty() }
        if (shown.isEmpty() || !PersonMaps.update(context, state)) return
        snapshot.value = snapshot.value.copy(picture = System.currentTimeMillis())
        shown.forEach { it.updateAll(context) }
    }

    /** Fetches the circle, but only if somebody looks at it on the home screen. */
    suspend fun refresh(context: Context) {
        val account = context.circle.session.account.value
        if (account == null || !(inUse(context) || WatchSync.connected(context))) return
        // Offline the widgets keep showing the old state together with its time.
        runCatching { Api.circle(account) }.onSuccess { publish(context, it) }
    }

    /** For a widget about to be drawn. Freshly placed ones have nothing stored yet and fetch it here. */
    suspend fun load(context: Context) {
        val app = context.circle
        val account = app.session.account.value
        if (account != null && app.session.circleCache == null) {
            // No redraw from here: the caller is drawing right now.
            runCatching { Api.circle(account) }.onSuccess { store(app, it) }
        }
        read(app).circle?.let { Addresses.resolve(app, it) }
        snapshot.value = read(app)
    }

    private fun store(app: CircleApp, state: CircleState) {
        app.session.circleCache = Api.json.encodeToString(CircleState.serializer(), state)
        app.session.circleCachedAt = System.currentTimeMillis()
    }
}

class RefreshAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Widgets.refresh(context)
        Widgets.redraw(context)
    }
}

private val colors = ColorProviders(light = lightColors, dark = darkColors)

/** Common frame of all widgets: brand colours and a rounded background. */
@Composable
fun WidgetFrame(padding: Int = 12, content: @Composable () -> Unit) {
    val frame: @Composable () -> Unit = {
        Box(
            GlanceModifier.fillMaxSize().appWidgetBackground().cornerRadius(28.dp)
                .background(GlanceTheme.colors.widgetBackground).padding(padding.dp),
        ) { content() }
    }
    // Wallpaper colours (Material You) from Android 12, brand palette before.
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) GlanceTheme { frame() } else GlanceTheme(colors) { frame() }
}

/** A single line of text instead of content, opening the app on tap. */
@Composable
fun Notice(context: Context, text: String) {
    Box(
        GlanceModifier.fillMaxSize().clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp))
    }
}

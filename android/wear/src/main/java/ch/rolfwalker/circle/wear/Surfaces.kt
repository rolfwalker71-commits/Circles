package ch.rolfwalker.circle.wear

import android.app.PendingIntent
import android.content.Intent
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import ch.rolfwalker.circle.shared.WatchState
import ch.rolfwalker.circle.shared.distanceText
import ch.rolfwalker.circle.shared.shortAge
import com.google.common.util.concurrent.ListenableFuture

/** Up to three people with distance and age; a tap opens the app. */
class CircleTile : TileService() {
    override fun onTileRequest(requestParams: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> =
        CallbackToFutureAdapter.getFuture { completer ->
            completer.set(
                TileBuilders.Tile.Builder()
                    .setResourcesVersion("1")
                    // Redraws the ages now and then even without news from the phone.
                    .setFreshnessIntervalMillis(10 * 60_000)
                    .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(Store.load(this))))
                    .build(),
            )
            "tile"
        }

    override fun onTileResourcesRequest(
        requestParams: RequestBuilders.ResourcesRequest,
    ): ListenableFuture<ResourceBuilders.Resources> = CallbackToFutureAdapter.getFuture { completer ->
        completer.set(ResourceBuilders.Resources.Builder().setVersion("1").build())
        "resources"
    }

    private fun text(value: String, size: Float, colour: Int = 0xFFFFFFFF.toInt()) =
        LayoutElementBuilders.Text.Builder()
            .setText(value)
            .setMaxLines(1)
            .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(colour)).build())
            .build()

    private fun layout(state: WatchState?): LayoutElementBuilders.LayoutElement {
        val column = LayoutElementBuilders.Column.Builder().addContent(text(state?.name ?: "Circle", 14f, 0xFF7FD1B9.toInt()))
        val now = System.currentTimeMillis()
        val me = state?.people?.firstOrNull { it.id == state.me }
        val others = state?.people.orEmpty().filter { it.id != state?.me }.take(3)
        if (others.isEmpty()) column.addContent(text("Öffne Circle am Handy", 13f))
        others.forEach { person ->
            val detail = listOfNotNull(
                if (person.paused) "pausiert" else distanceText(me, person),
                person.time?.let { shortAge(it, now) },
            ).joinToString(" · ")
            column.addContent(LayoutElementBuilders.Spacer.Builder().setHeight(dp(6f)).build())
            column.addContent(text(person.name, 16f))
            column.addContent(text(detail, 12f, 0xFFB4C5BE.toInt()))
        }
        val open = ModifiersBuilders.Clickable.Builder()
            .setId("open")
            .setOnClick(
                ActionBuilders.LaunchAction.Builder()
                    .setAndroidActivity(
                        ActionBuilders.AndroidActivity.Builder()
                            .setPackageName(packageName)
                            .setClassName(MainActivity::class.java.name)
                            .build(),
                    )
                    .build(),
            )
            .build()
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(ModifiersBuilders.Modifiers.Builder().setClickable(open).build())
            .addContent(column.build())
            .build()
    }
}

/** For the watch face: the nearest other person with the distance. */
class CircleComplication : SuspendingComplicationDataSourceService() {
    private fun data(title: String, text: String): ShortTextComplicationData {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        return ShortTextComplicationData.Builder(
            PlainComplicationText.Builder(text).build(),
            PlainComplicationText.Builder("$title $text").build(),
        ).setTitle(PlainComplicationText.Builder(title).build()).setTapAction(open).build()
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.SHORT_TEXT) data("Anna", "2.3 km") else null

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val state = Store.load(this) ?: return data("Circle", "–")
        val me = state.people.firstOrNull { it.id == state.me }
        val nearest = state.people
            .filter { it.id != state.me && !it.paused && it.lat != null && it.lon != null }
            .minByOrNull { p -> me?.lat?.let { (p.lat!! - it) * (p.lat!! - it) + (p.lon!! - me.lon!!) * (p.lon!! - me.lon!!) } ?: 0.0 }
            ?: return data("Circle", "–")
        return data(nearest.name.take(7), distanceText(me, nearest) ?: "–")
    }
}

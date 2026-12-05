package ch.rolfwalker.circle.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.notify.mapSnapshot
import ch.rolfwalker.circle.ui.MapStyle
import java.io.File
import java.time.Instant
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng

/** The faded map behind each person on the widgets: their surroundings, rendered when they have moved. */
object PersonMaps {
    // Small on purpose: Android limits how many bytes of pictures a widget may hold.
    private const val WIDTH = 540
    private const val HEIGHT = 270

    private fun folder(context: Context) = File(context.filesDir, "personmaps")
    private fun file(context: Context, id: Int) = File(folder(context), "$id.png")
    private fun prefs(context: Context) = context.getSharedPreferences("personmaps", Context.MODE_PRIVATE)

    fun read(context: Context, id: Int): Bitmap? = file(context, id).takeIf { it.exists() }
        ?.let { BitmapFactory.decodeFile(it.path, BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }) }

    fun delete(context: Context) {
        folder(context).deleteRecursively()
        prefs(context).edit().clear().apply()
    }

    private fun shown(member: Member, now: Instant) =
        member.position != null && member.pausedUntil?.let(Format::parse)?.isAfter(now) != true

    /** Returns true if any picture changed. */
    suspend fun update(context: Context, state: CircleState): Boolean {
        val now = Instant.now()
        val visible = state.members.filter { shown(it, now) }
        var changed = false
        // Nothing stays behind of somebody who has left or pauses.
        folder(context).listFiles()?.forEach { old ->
            if (visible.none { "${it.id}.png" == old.name }) changed = old.delete() || changed
        }
        val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        val style = MapStyle.load(context)
        for (member in visible) {
            val position = member.position!!
            // About 100 m: a jumping position does not cost a new map every minute.
            val key = "4,%.3f,%.3f,%b,%s".format(position.lat, position.lon, dark, style.name)
            if (file(context, member.id).exists() && prefs(context).getString("${member.id}", null) == key) continue
            val camera = CameraPosition.Builder().target(LatLng(position.lat, position.lon)).zoom(14.0).build()
            // Without a connection the others would fail just the same.
            val snapshot = runCatching { mapSnapshot(context, camera, 480, 240) }.getOrNull() ?: break
            folder(context).mkdirs()
            file(context, member.id).outputStream().use { faded(snapshot.bitmap, dark).compress(Bitmap.CompressFormat.PNG, 100, it) }
            prefs(context).edit().putString("${member.id}", key).apply()
            changed = true
        }
        return changed
    }

    /** Pale enough for text on top. */
    private fun faded(map: Bitmap, dark: Boolean): Bitmap {
        val picture = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(picture)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(map, null, Rect(0, 0, WIDTH, HEIGHT), paint)
        canvas.drawColor(if (dark) 0xA6101916.toInt() else 0x99F4FBF8.toInt())
        return picture
    }
}

package ch.rolfwalker.circle.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.notify.mapSnapshot
import ch.rolfwalker.circle.ui.personMarker
import java.io.File
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/** The picture behind the map widget: everybody on one section of the map, rendered now and then. */
object MiniMap {
    private const val WIDTH = 320
    private const val HEIGHT = 280

    private fun file(context: Context) = File(context.filesDir, "minimap.png")

    fun read(context: Context): Bitmap? = file(context).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) }

    fun delete(context: Context) {
        file(context).delete()
        context.getSharedPreferences("minimap", Context.MODE_PRIVATE).edit().clear().apply()
    }

    /** Centre and zoom that show all points with room for the pictures. */
    fun frame(points: List<Pair<Double, Double>>): Triple<Double, Double, Double> {
        fun mercator(lat: Double) = ln(tan(Math.PI / 4 + Math.toRadians(lat) / 2))
        val south = points.minOf { it.first }
        val north = points.maxOf { it.first }
        val west = points.minOf { it.second }
        val east = points.maxOf { it.second }
        // Vector maps use 512 px tiles: the world is 512 * 2^zoom wide.
        val across = max((east - west) / 360, 1e-9)
        val down = max((mercator(north) - mercator(south)) / (2 * Math.PI), 1e-9)
        val zoom = min(log2((WIDTH - 80) / (512 * across)), log2((HEIGHT - 80) / (512 * down))).coerceIn(2.0, 14.5)
        return Triple((south + north) / 2, (west + east) / 2, zoom)
    }

    /** Renders anew if somebody has moved (or after 30 minutes). Returns true if the picture changed. */
    suspend fun update(context: Context, state: CircleState): Boolean {
        val located = state.members.filter { it.position != null }
        if (located.isEmpty()) return false
        // About 100 m: a jumping position does not cost a new map every minute.
        val key = located.joinToString { "%d:%.3f,%.3f,%s".format(it.id, it.position!!.lat, it.position.lon, it.avatar) }
        val prefs = context.getSharedPreferences("minimap", Context.MODE_PRIVATE)
        val fresh = System.currentTimeMillis() - prefs.getLong("at", 0) < 30 * 60_000
        if (file(context).exists() && fresh && prefs.getString("key", null) == key) return false

        val (lat, lon, zoom) = frame(located.map { it.position!!.lat to it.position.lon })
        val camera = CameraPosition.Builder().target(LatLng(lat, lon)).zoom(zoom).build()
        val snapshot = runCatching { mapSnapshot(context, camera, WIDTH, HEIGHT) }.getOrNull() ?: return false
        val picture = snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(picture)
        located.forEach { member ->
            val point = snapshot.pixelForLatLng(LatLng(member.position!!.lat, member.position.lon))
            val marker = personMarker(context, member)
            canvas.drawBitmap(marker, point.x - marker.width / 2f, point.y - marker.height / 2f, null)
        }
        file(context).outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
        prefs.edit().putString("key", key).putLong("at", System.currentTimeMillis()).apply()
        return true
    }
}

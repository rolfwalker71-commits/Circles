package ch.rolfwalker.circle.notify

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import ch.rolfwalker.circle.ui.Brand
import ch.rolfwalker.circle.ui.MapStyle
import androidx.compose.ui.graphics.toArgb
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.Style
import org.maplibre.android.snapshotter.MapSnapshot
import org.maplibre.android.snapshotter.MapSnapshotter

/**
 * A still map in the person's chosen design, rendered on the phone. Returns null if the map cannot be
 * loaded in time; callers must be fine without a picture.
 */
suspend fun mapSnapshot(context: Context, camera: CameraPosition, width: Int, height: Int): MapSnapshot? =
    withTimeoutOrNull(12_000) {
        withContext(Dispatchers.Main) {
            MapLibre.getInstance(context.applicationContext)
            val dark = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            val options = MapSnapshotter.Options(width, height)
                .withStyleBuilder(Style.Builder().fromUri(MapStyle.load(context).url(dark)))
                .withCameraPosition(camera)
                .withPixelRatio(context.resources.displayMetrics.density)
                .withLogo(false)
            val snapshotter = MapSnapshotter(context.applicationContext, options)
            try {
                suspendCancellableCoroutine { continuation ->
                    snapshotter.start({ if (continuation.isActive) continuation.resume(it) }) {
                        if (continuation.isActive) continuation.resume(null)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                snapshotter.cancel()
                throw e
            }
        }
    }

/** The picture for a notification: the surroundings, the accuracy circle and the person in the middle. */
suspend fun eventPicture(context: Context, lat: Double, lon: Double, accuracy: Float, marker: Bitmap): Bitmap? {
    val here = LatLng(lat, lon)
    val camera = CameraPosition.Builder().target(here).zoom(if (accuracy > 300) 13.0 else 15.0).build()
    val snapshot = mapSnapshot(context, camera, 360, 180) ?: return null
    val picture = snapshot.bitmap.copy(Bitmap.Config.ARGB_8888, true)
    val canvas = Canvas(picture)
    val x = picture.width / 2f
    val y = picture.height / 2f
    // How many pixels the accuracy is: project a point that far north of the position.
    val north = LatLng(lat + accuracy / 111_320.0, lon)
    val radius = kotlin.math.abs(snapshot.pixelForLatLng(here).y - snapshot.pixelForLatLng(north).y)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    paint.color = (Brand.pine.toArgb() and 0x00FFFFFF) or 0x30000000
    canvas.drawCircle(x, y, radius, paint)
    canvas.drawBitmap(marker, x - marker.width / 2f, y - marker.height / 2f, null)
    return picture
}

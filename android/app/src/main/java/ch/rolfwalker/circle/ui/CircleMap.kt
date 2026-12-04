package ch.rolfwalker.circle.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import java.time.Instant
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

private val colors = intArrayOf(0xFF1F6F5C.toInt(), 0xFF3559A8.toInt(), 0xFF9C3D6B.toInt(), 0xFFB5651D.toInt(), 0xFF5E4B8B.toInt())

fun memberColor(id: Int): Int = colors[Math.floorMod(id, colors.size)]

/** Positions older than this are shown in grey. */
fun isStale(member: Member): Boolean =
    member.position?.let { Instant.now().epochSecond - Format.parse(it.time).epochSecond > 30 * 60 } ?: true

private fun marker(member: Member, density: Float): Bitmap {
    val size = (44 * density).toInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val center = size / 2f
    paint.color = android.graphics.Color.WHITE
    canvas.drawCircle(center, center, center, paint)
    paint.color = if (isStale(member)) android.graphics.Color.GRAY else memberColor(member.id)
    canvas.drawCircle(center, center, center - 3 * density, paint)
    paint.color = android.graphics.Color.WHITE
    paint.textAlign = Paint.Align.CENTER
    paint.textSize = 16 * density
    paint.typeface = Typeface.DEFAULT_BOLD
    canvas.drawText(Format.initials(member.name), center, center - (paint.ascent() + paint.descent()) / 2, paint)
    return bitmap
}

/** [focus] pairs a member id with a counter so that tapping the same person again re-centres. */
@Composable
fun CircleMap(members: List<Member>, focus: Pair<Int, Int>?, mapStyle: MapStyle, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var fitted by remember { mutableStateOf(false) }

    val view = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(null)
            getMapAsync { it.cameraPosition = CameraPosition.Builder().target(LatLng(46.8, 8.2)).zoom(6.5).build() }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            view.onPause()
            view.onStop()
            view.onDestroy()
        }
    }

    val styleUrl = mapStyle.url(dark)
    LaunchedEffect(view, styleUrl) {
        view.getMapAsync { ready ->
            map = ready
            style = null
            ready.setStyle(Style.Builder().fromUri(styleUrl)) { loaded ->
                loaded.addSource(GeoJsonSource("members"))
                loaded.addLayer(
                    SymbolLayer("members", "members").withProperties(
                        PropertyFactory.iconImage(Expression.get("icon")),
                        PropertyFactory.iconAllowOverlap(true),
                        PropertyFactory.iconIgnorePlacement(true),
                    ),
                )
                style = loaded
            }
        }
    }

    LaunchedEffect(style, members) {
        val current = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val located = members.filter { it.position != null }
        val features = located.map { member ->
            val icon = "member-${member.id}"
            current.addImage(icon, marker(member, context.resources.displayMetrics.density))
            Feature.fromGeometry(Point.fromLngLat(member.position!!.lon, member.position.lat)).apply {
                addStringProperty("icon", icon)
            }
        }
        current.getSourceAs<GeoJsonSource>("members")?.setGeoJson(FeatureCollection.fromFeatures(features))
        if (!fitted && located.isNotEmpty()) {
            fitted = true
            val points = located.map { LatLng(it.position!!.lat, it.position.lon) }
            val update = if (points.distinct().size == 1) {
                CameraUpdateFactory.newLatLngZoom(points[0], 14.0)
            } else {
                CameraUpdateFactory.newLatLngBounds(
                    LatLngBounds.Builder().includes(points).build(),
                    (64 * context.resources.displayMetrics.density).toInt(),
                )
            }
            map?.moveCamera(update)
        }
    }

    LaunchedEffect(focus) {
        val position = members.firstOrNull { it.id == focus?.first }?.position ?: return@LaunchedEffect
        map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(position.lat, position.lon), 15.0))
    }

    AndroidView(factory = { view }, modifier = modifier)
}

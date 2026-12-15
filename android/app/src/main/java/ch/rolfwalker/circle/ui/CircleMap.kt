package ch.rolfwalker.circle.ui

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
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Place
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** A place from a notification, marked on the map until closed. */
data class Spot(val lat: Double, val lon: Double, val title: String) {
    companion object {
        const val LAT = "spot.lat"
        const val LON = "spot.lon"
        const val TITLE = "spot.title"
    }
}

/** Where to move the camera; [seq] makes a repeated tap on the same target count again. */
data class Focus(val lat: Double, val lon: Double, val seq: Int)

/** A MapLibre view bound to the lifecycle, centred on Switzerland until told otherwise. */
@Composable
fun rememberMapView(start: LatLng = LatLng(46.8, 8.2), zoom: Double = 6.5): MapView {
    val context = LocalContext.current
    val view = remember {
        MapLibre.getInstance(context)
        MapView(context).apply {
            onCreate(null)
            getMapAsync { it.cameraPosition = CameraPosition.Builder().target(start).zoom(zoom).build() }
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
    return view
}

private fun symbols(id: String, anchor: String = Property.ICON_ANCHOR_CENTER) = SymbolLayer(id, id).withProperties(
    PropertyFactory.iconImage(Expression.get("icon")),
    PropertyFactory.iconAnchor(anchor),
    PropertyFactory.iconAllowOverlap(true),
    PropertyFactory.iconIgnorePlacement(true),
)

/** [bottomInset] is the height in pixels covered by the list below, so that nobody hides behind it. */
@Composable
fun CircleMap(
    members: List<Member>,
    places: List<Place>,
    focus: Focus?,
    mapStyle: MapStyle,
    bottomInset: Int,
    modifier: Modifier = Modifier,
    spot: Spot? = null,
    /** Routes of the running trips, keyed by trip so that a new one moves the camera to it. */
    routes: Map<String, List<List<Double>>> = emptyMap(),
) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    var fitted by remember { mutableStateOf(false) }
    val view = rememberMapView()

    val styleUrl = mapStyle.url(isSystemInDarkTheme())
    LaunchedEffect(view, styleUrl) {
        view.getMapAsync { ready ->
            map = ready
            style = null
            ready.setStyle(Style.Builder().fromUri(styleUrl)) { loaded ->
                loaded.addSource(GeoJsonSource("routes"))
                loaded.addSource(GeoJsonSource("goals"))
                loaded.addLayer(LineLayer("routes-edge", "routes").withProperties(
                    PropertyFactory.lineColor("#FFFFFF"),
                    PropertyFactory.lineWidth(8f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                ))
                loaded.addLayer(LineLayer("routes", "routes").withProperties(
                    PropertyFactory.lineColor("#2F6FED"),
                    PropertyFactory.lineWidth(5f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                ))
                loaded.addLayer(CircleLayer("goals", "goals").withProperties(
                    PropertyFactory.circleRadius(8f),
                    PropertyFactory.circleColor("#2F6FED"),
                    PropertyFactory.circleStrokeColor("#FFFFFF"),
                    PropertyFactory.circleStrokeWidth(3f),
                ))
                loaded.addSource(GeoJsonSource("places"))
                loaded.addSource(GeoJsonSource("members"))
                loaded.addSource(GeoJsonSource("spot"))
                loaded.addLayer(CircleLayer("spot", "spot").withProperties(
                    PropertyFactory.circleRadius(14f),
                    PropertyFactory.circleColor("#F4B942"),
                    PropertyFactory.circleStrokeColor("#FFFFFF"),
                    PropertyFactory.circleStrokeWidth(3f),
                ))
                loaded.addLayer(symbols("places"))
                loaded.addLayer(symbols("members", Property.ICON_ANCHOR_BOTTOM))
                style = loaded
            }
        }
    }

    // Keep logo and attribution (required by the map providers) above the list.
    LaunchedEffect(map, bottomInset) {
        val ready = map ?: return@LaunchedEffect
        val margin = bottomInset + (8 * density).toInt()
        ready.uiSettings.setLogoMargins((8 * density).toInt(), 0, 0, margin)
        ready.uiSettings.setAttributionMargins((96 * density).toInt(), 0, 0, margin)
    }

    LaunchedEffect(style, places) {
        val current = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val features = places.map { place ->
            val icon = "place-${place.icon}"
            current.addImage(icon, placeMarker(context, place.icon))
            Feature.fromGeometry(Point.fromLngLat(place.lon, place.lat)).apply { addStringProperty("icon", icon) }
        }
        current.getSourceAs<GeoJsonSource>("places")?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    LaunchedEffect(style, members) {
        val current = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val located = members.filter { it.position != null }
        val features = located.map { member ->
            val icon = "member-${member.id}"
            current.addImage(icon, personPin(context, member))
            Feature.fromGeometry(Point.fromLngLat(member.position!!.lon, member.position.lat)).apply {
                addStringProperty("icon", icon)
            }
        }
        current.getSourceAs<GeoJsonSource>("members")?.setGeoJson(FeatureCollection.fromFeatures(features))
        if (!fitted && spot == null && located.isNotEmpty()) {
            fitted = true
            val points = located.map { LatLng(it.position!!.lat, it.position.lon) }
            val side = (56 * density).toInt()
            val update = if (points.distinct().size == 1) {
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(points[0]).zoom(14.0)
                        .padding(0.0, 0.0, 0.0, bottomInset.toDouble()).build(),
                )
            } else {
                CameraUpdateFactory.newLatLngBounds(
                    LatLngBounds.Builder().includes(points).build(),
                    side, side * 3, side + side / 2, side + bottomInset,
                )
            }
            map?.moveCamera(update)
        }
    }

    LaunchedEffect(style, routes) {
        val current = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val lines = routes.values.filter { it.size > 1 }.map { line -> line.map { Point.fromLngLat(it[1], it[0]) } }
        current.getSourceAs<GeoJsonSource>("routes")?.setGeoJson(
            FeatureCollection.fromFeatures(lines.map { Feature.fromGeometry(LineString.fromLngLats(it)) }),
        )
        current.getSourceAs<GeoJsonSource>("goals")?.setGeoJson(
            FeatureCollection.fromFeatures(lines.map { Feature.fromGeometry(it.last()) }),
        )
    }

    // Show a newly announced route as a whole, once.
    var shown by remember { mutableStateOf(emptySet<String>()) }
    LaunchedEffect(map, routes.keys) {
        val ready = map ?: return@LaunchedEffect
        val fresh = routes.entries.firstOrNull { it.key !in shown && it.value.size > 1 } ?: return@LaunchedEffect
        shown = routes.keys.toSet()
        if (spot != null) return@LaunchedEffect
        fitted = true
        val side = (48 * density).toInt()
        ready.animateCamera(
            CameraUpdateFactory.newLatLngBounds(
                LatLngBounds.Builder().includes(fresh.value.map { LatLng(it[0], it[1]) }).build(),
                side, side * 3, side + side / 2, side + bottomInset,
            ),
        )
    }

    LaunchedEffect(style, spot) {
        val current = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val features = listOfNotNull(spot?.let { Feature.fromGeometry(Point.fromLngLat(it.lon, it.lat)) })
        current.getSourceAs<GeoJsonSource>("spot")?.setGeoJson(FeatureCollection.fromFeatures(features))
        if (spot != null) {
            fitted = true
            map?.moveCamera(
                CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder().target(LatLng(spot.lat, spot.lon)).zoom(15.5)
                        .padding(0.0, 0.0, 0.0, bottomInset.toDouble()).build(),
                ),
            )
        }
    }

    LaunchedEffect(focus) {
        val target = focus ?: return@LaunchedEffect
        map?.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(target.lat, target.lon)).zoom(15.0)
                    .padding(0.0, 0.0, 0.0, bottomInset.toDouble()).build(),
            ),
        )
    }

    AndroidView(factory = { view }, modifier = modifier)
}

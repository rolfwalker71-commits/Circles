package ch.rolfwalker.circle.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.Member
import ch.rolfwalker.circle.core.Segment
import ch.rolfwalker.circle.core.segmentText
import java.time.LocalDate
import java.time.ZoneId
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/** One day of one person: the ways on the map, stays and ways as a list below. */
@Composable
fun HistoryScreen(account: Account, member: Member, retentionDays: Int, mapStyle: MapStyle, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    val context = LocalContext.current
    val zone = remember { ZoneId.systemDefault() }
    var epochDay by rememberSaveable(member.id) { mutableLongStateOf(LocalDate.now(zone).toEpochDay()) }
    val day = LocalDate.ofEpochDay(epochDay)
    val today = LocalDate.now(zone)
    var segments by remember { mutableStateOf<List<Segment>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var selected by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(epochDay) {
        segments = null
        error = null
        selected = null
        runCatching {
            Api.history(
                account, member.id,
                day.atStartOfDay(zone).toInstant().toString(),
                day.plusDays(1).atStartOfDay(zone).toInstant().toString(),
            )
        }.onSuccess { segments = it }.onFailure { error = it.localizedMessage ?: "Server nicht erreichbar" }
    }

    val view = rememberMapView()
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val darkMode = isSystemInDarkTheme()
    val density = context.resources.displayMetrics.density
    LaunchedEffect(view, mapStyle, darkMode) {
        view.getMapAsync { ready ->
            map = ready
            ready.setStyle(mapStyle.builder(context, darkMode)) { loaded ->
                loaded.addSource(GeoJsonSource("ways"))
                loaded.addSource(GeoJsonSource("stays"))
                loaded.addLayer(LineLayer("ways", "ways").withProperties(
                    // Mint on the dark map, pine on the light ones.
                    PropertyFactory.lineColor(if (darkMode && mapStyle != MapStyle.SWISSTOPO && mapStyle != MapStyle.AERIAL) "#4DF0C0" else "#1F6F5C"),
                    PropertyFactory.lineWidth(6f),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                ))
                loaded.addLayer(CircleLayer("stays", "stays").withProperties(
                    PropertyFactory.circleRadius(9f),
                    PropertyFactory.circleColor("#F4B942"),
                    PropertyFactory.circleStrokeColor("#FFFFFF"),
                    PropertyFactory.circleStrokeWidth(3f),
                ))
                style = loaded
            }
        }
    }

    // Draws the day and moves to the selected part, or to all of it.
    LaunchedEffect(style, segments, selected) {
        val current = style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        val list = segments.orEmpty()
        current.getSourceAs<GeoJsonSource>("ways")?.setGeoJson(FeatureCollection.fromFeatures(
            list.filter { it.type == "trip" && it.points.size > 1 }
                .map { s -> Feature.fromGeometry(LineString.fromLngLats(s.points.map { Point.fromLngLat(it[1], it[0]) })) },
        ))
        current.getSourceAs<GeoJsonSource>("stays")?.setGeoJson(FeatureCollection.fromFeatures(
            list.filter { it.lat != null && it.lon != null }.map { Feature.fromGeometry(Point.fromLngLat(it.lon!!, it.lat!!)) },
        ))
        val shown = selected?.let { listOfNotNull(list.getOrNull(it)) } ?: list
        val points = shown.flatMap { s ->
            if (s.lat != null && s.lon != null) listOf(LatLng(s.lat, s.lon)) else s.points.map { LatLng(it[0], it[1]) }
        }.distinct()
        val side = (48 * density).toInt()
        when {
            points.size == 1 -> map?.animateCamera(CameraUpdateFactory.newLatLngZoom(points[0], 15.0))
            points.size > 1 -> map?.animateCamera(
                CameraUpdateFactory.newLatLngBounds(LatLngBounds.Builder().includes(points).build(), side),
            )
        }
    }

    val header: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
            Text("Verlauf von ${member.name}", style = MaterialTheme.typography.titleLarge)
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { epochDay-- }, enabled = day > today.minusDays(retentionDays.toLong() - 1)) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Tag zurück")
            }
            Text(
                when (day) {
                    today -> "Heute, ${Format.date(day)}"
                    today.minusDays(1) -> "Gestern, ${Format.date(day)}"
                    else -> Format.date(day)
                },
                Modifier.weight(1f),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(onClick = { epochDay++ }, enabled = day < today) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Tag vor")
            }
        }
    }
    val parts: @Composable (Modifier) -> Unit = { modifier ->
        LazyColumn(modifier) {
                val list = segments
                when {
                    error != null -> item { Text(error!!, Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error) }
                    list == null -> item { Text("Lädt …", Modifier.padding(24.dp)) }
                    list.isEmpty() -> item {
                        Text("Für diesen Tag gibt es keine Wege und Aufenthalte.", Modifier.padding(24.dp))
                    }
                    // Newest first, like a diary read backwards.
                    else -> itemsIndexed(list.reversed()) { reversed, segment ->
                        val index = list.lastIndex - reversed
                        val (title, detail) = segmentText(segment)
                        ListItem(
                            modifier = Modifier.clickable { selected = if (selected == index) null else index },
                            colors = ListItemDefaults.colors(
                                containerColor = if (selected == index) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surface,
                            ),
                            leadingContent = {
                                Icon(if (segment.type == "stay") Icons.Default.Place else Icons.Default.Timeline, null)
                            },
                            headlineContent = { Text(title) },
                            supportingContent = { Text(detail) },
                        )
                    }
                }
            }
    }
    Surface(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            // Tablets and unfolded phones: list and map side by side, as on the live map.
            if (maxWidth >= 700.dp) {
                Row {
                    Column(Modifier.width(380.dp).fillMaxHeight()) {
                        header()
                        parts(Modifier.fillMaxWidth().weight(1f))
                    }
                    AndroidView(factory = { view }, modifier = Modifier.weight(1f).fillMaxHeight().clipToBounds())
                }
            } else {
                Column {
                    header()
                    AndroidView(factory = { view }, modifier = Modifier.fillMaxWidth().weight(1f).clipToBounds())
                    parts(Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
    }
}

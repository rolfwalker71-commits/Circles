package ch.rolfwalker.circle.ui

import android.location.Geocoder
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.Place
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style

/** Creates or changes a favourite: move the map until the pin sits on the right spot. */
@Composable
fun PlaceEditor(account: Account, place: Place, mapStyle: MapStyle, onClose: (saved: Boolean) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focus = LocalFocusManager.current
    var name by remember { mutableStateOf(place.name.ifBlank { placeKinds[place.icon]?.label.orEmpty() }) }
    var kind by remember { mutableStateOf(place.icon) }
    var radius by remember { mutableFloatStateOf(place.radius.toFloat()) }
    var query by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var metresPerPixel by remember { mutableDoubleStateOf(0.0) }
    val view = rememberMapView(LatLng(place.lat, place.lon), 15.0)
    val styleUrl = mapStyle.url(isSystemInDarkTheme())
    BackHandler { onClose(false) }

    LaunchedEffect(view, styleUrl) {
        view.getMapAsync {
            map = it
            it.setStyle(Style.Builder().fromUri(styleUrl))
        }
    }
    DisposableEffect(map) {
        val ready = map
        val listener = MapLibreMap.OnCameraMoveListener {
            val target = ready?.cameraPosition?.target
            if (target != null) metresPerPixel = ready.projection.getMetersPerPixelAtLatitude(target.latitude)
        }
        ready?.addOnCameraMoveListener(listener)
        listener.onCameraMove()
        onDispose { ready?.removeOnCameraMoveListener(listener) }
    }

    fun search() {
        if (query.isBlank()) return
        focus.clearFocus() // Closes the keyboard so the result is visible.
        scope.launch {
            val hit = withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { Geocoder(context).getFromLocationName(query, 1)?.firstOrNull() }.getOrNull()
            }
            if (hit == null) {
                error = "Adresse nicht gefunden"
            } else {
                error = null
                map?.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(hit.latitude, hit.longitude), 16.0))
            }
        }
    }

    fun submit(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            runCatching { action() }
                .onSuccess { onClose(true) }
                .onFailure { error = it.localizedMessage ?: "Das hat nicht geklappt." }
            busy = false
        }
    }

    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { onClose(false) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") }
            Text(
                if (place.id == 0) "Neuer Favorit" else "Favorit bearbeiten",
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge,
            )
            if (place.id != 0) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Favorit löschen") }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("Adresse suchen") },
            singleLine = true,
            trailingIcon = { IconButton(onClick = ::search) { Icon(Icons.Default.Search, "Suchen") } },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        )
        Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp).clipToBounds(), contentAlignment = Alignment.Center) {
            AndroidView(factory = { view }, modifier = Modifier.fillMaxSize())
            val colour = MaterialTheme.colorScheme.primary
            Canvas(Modifier.fillMaxSize()) {
                if (metresPerPixel > 0) drawCircle(colour.copy(alpha = 0.18f), (radius / metresPerPixel).toFloat())
            }
            // The tip of the pin marks the centre.
            Icon(Icons.Default.LocationOn, null, Modifier.size(48.dp).offset(y = (-22).dp), tint = colour)
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(placeKinds.entries.toList(), key = { it.key }) { (key, entry) ->
                    FilterChip(
                        selected = key == kind,
                        onClick = {
                            // Suggest the label as name while the user has not typed their own.
                            if (name.isBlank() || name == placeKinds[kind]?.label) name = entry.label
                            kind = key
                        },
                        label = { Text(entry.label) },
                        leadingIcon = { Icon(painterResource(entry.icon), null, Modifier.size(18.dp)) },
                    )
                }
            }
            OutlinedTextField(name, { name = it.take(40) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("Umkreis: ${radius.roundToInt()} m")
            Slider(radius, { radius = (it / 50).roundToInt() * 50f }, valueRange = 50f..500f)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                enabled = name.isNotBlank() && !busy && map != null,
                onClick = {
                    val target = map?.cameraPosition?.target ?: return@Button
                    val result = Place(place.id, name.trim(), kind, target.latitude, target.longitude, radius.roundToInt())
                    submit { Api.savePlace(account, result) }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Speichern") }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("«${place.name}» löschen?") },
            text = { Text("Der Favorit verschwindet für alle im Kreis.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    submit { Api.deletePlace(account, place.id) }
                }) { Text("Löschen") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Abbrechen") } },
        )
    }
}

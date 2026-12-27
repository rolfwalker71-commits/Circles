package ch.rolfwalker.circle.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.ApiException
import kotlinx.coroutines.launch

@Composable
fun AvatarScreen(account: Account, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    // The system picker needs no permission; the picture is scaled to a square here before it is uploaded.
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            busy = true
            error = null
            scope.launch {
                try {
                    Api.uploadAvatar(account, AvatarCache.prepare(context, uri))
                    onDone()
                } catch (e: ApiException) {
                    error = if (e.status == 404 || e.status == 405) "Der Server muss zuerst aktualisiert werden." else e.message
                } catch (e: java.io.IOException) {
                    error = e.message ?: "Server nicht erreichbar"
                }
                busy = false
            }
        }
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Wähle dein Bild", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("So erkennen dich die anderen auf der Karte.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.OutlinedButton(
            enabled = !busy,
            onClick = {
                pick.launch(
                    androidx.activity.result.PickVisualMediaRequest(
                        androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly,
                    ),
                )
            },
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().height(48.dp),
        ) { Text("Eigenes Foto wählen") }
        LazyVerticalGrid(
            GridCells.Adaptive(96.dp),
            Modifier.weight(1f).widthIn(max = 520.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(avatars.entries.toList(), key = { it.key }) { (key, picture) ->
                val selected = key == chosen
                Image(
                    painterResource(picture),
                    contentDescription = "Bild ${avatars.keys.indexOf(key) + 1}",
                    modifier = Modifier.aspectRatio(1f)
                        .border(4.dp, if (selected) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape)
                        .padding(6.dp).clip(CircleShape)
                        .selectable(selected = selected, role = Role.RadioButton) { chosen = key },
                )
            }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        Button(
            enabled = chosen != null && !busy,
            onClick = {
                busy = true
                scope.launch {
                    try {
                        Api.setAvatar(account, chosen)
                        onDone()
                    } catch (e: ApiException) {
                        // An older server does not know profiles yet.
                        error = if (e.status == 404) "Der Server muss zuerst aktualisiert werden." else e.message
                    } catch (e: java.io.IOException) {
                        error = "Server nicht erreichbar"
                    }
                    busy = false
                }
            },
            modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth().height(52.dp),
        ) { Text("Speichern") }
        TextButton(onClick = onDone) { Text("Später wählen") }
    }
}

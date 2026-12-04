package ch.rolfwalker.circle.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.BuildConfig
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Format
import ch.rolfwalker.circle.core.NoticeKind
import ch.rolfwalker.circle.core.Release
import ch.rolfwalker.circle.notify.Choices
import ch.rolfwalker.circle.notify.Notifier
import ch.rolfwalker.circle.notify.Push
import ch.rolfwalker.circle.tracking.Tracking
import ch.rolfwalker.circle.update.Updates
import java.io.File
import java.time.Instant
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(account: Account, onSetup: () -> Unit, onProfile: () -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    var confirmLeave by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopAppBar(
            title = { Text("Einstellungen") },
            navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Zurück") } },
            windowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        )
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Entry("Mein Bild ändern", onClick = onProfile)
            Entry("Einrichtung und Berechtigungen", onClick = onSetup)

            Section("Meldungen")
            Notices(context)

            Section("App-Update")
            Update(context)

            Section("Verbindung")
            val last = context.circle.session.lastUpload
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Server: ${Uri.parse(account.server).host}")
                Text("Zuletzt übertragen: " + if (last == 0L) "noch nie" else Format.dateTime(Instant.ofEpochMilli(last)))
                Text("Wartende Positionen: ${context.circle.queue.size()}")
                Text(if (Push.available(context)) "Meldungen: sofort (Push)" else "Meldungen: verzögert, Push nicht eingerichtet")
            }
            TextButton(onClick = { confirmLeave = true }, Modifier.padding(start = 4.dp, top = 16.dp)) {
                Text("Abmelden", color = MaterialTheme.colorScheme.error)
            }
        }
    }

    if (confirmLeave) AlertDialog(
        onDismissRequest = { confirmLeave = false },
        title = { Text("Wirklich abmelden?") },
        text = { Text("Die Ortung endet. Dein Verlauf bleibt auf dem Server, bis der Verwalter dich entfernt. Zum Wiederbeitreten braucht es eine neue Einladung.") },
        confirmButton = {
            TextButton(onClick = {
                confirmLeave = false
                Tracking.stop(context)
                context.circle.queue.clear()
                context.circle.session.clear()
            }) { Text("Abmelden") }
        },
        dismissButton = { TextButton(onClick = { confirmLeave = false }) { Text("Abbrechen") } },
    )
}

@Composable
private fun Section(title: String) {
    HorizontalDivider(Modifier.padding(top = 16.dp))
    Text(
        title,
        Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
}

private val plain @Composable get() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun Entry(title: String, onClick: () -> Unit) {
    ListItem(headlineContent = { Text(title) }, modifier = Modifier.clickable(onClick = onClick), colors = plain)
}

@Composable
private fun Notices(context: Context) {
    var off by remember { mutableStateOf(Choices.off(context)) }
    NoticeKind.entries.forEach { kind ->
        val on = kind.kind !in off
        ListItem(
            headlineContent = { Text(kind.label) },
            supportingContent = { Text(kind.hint) },
            trailingContent = { Switch(checked = on, onCheckedChange = null) },
            modifier = Modifier.toggleable(value = on, role = Role.Switch) {
                Choices.set(context, kind, it)
                off = Choices.off(context)
            },
            colors = plain,
        )
    }
    ListItem(
        headlineContent = { Text("SOS") },
        supportingContent = { Text("Bleibt immer eingeschaltet") },
        trailingContent = { Switch(checked = true, onCheckedChange = null, enabled = false) },
        colors = plain,
    )
    Text(
        "Gilt für dieses Handy. Welche Personen und Orte Ankunft und Abfahrt melden, stellst du bei den Favoriten ein.",
        Modifier.padding(horizontal = 16.dp),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    TextButton(
        onClick = {
            Notifier.createChannels(context)
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
            )
        },
        modifier = Modifier.padding(start = 4.dp),
    ) { Text("Ton und Anzeige in Android") }
}

private sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Loading(val release: Release) : UpdateState
    data class Ready(val release: Release, val file: File) : UpdateState
    data class Failed(val message: String) : UpdateState
}

@Composable
private fun Update(context: Context) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<UpdateState>(UpdateState.Idle) }
    var progress by remember { mutableFloatStateOf(0f) }

    fun attempt(failure: String, block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            state = UpdateState.Failed("$failure ${e.message.orEmpty()}".trim())
        }
    }

    fun install(file: File) {
        if (Updates.mayInstall(context)) Updates.install(context, file) else Updates.allowInstall(context)
    }

    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Installiert: Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        when (val current = state) {
            UpdateState.Checking -> Text("Suche …")
            UpdateState.Current -> Text("Du hast die neuste Version.")
            is UpdateState.Available -> {
                val megabytes = String.format(Locale.forLanguageTag("de-CH"), "%.1f", current.release.size / 1_000_000.0)
                Text("Version ${current.release.name} (${current.release.code}) ist verfügbar, $megabytes MB.")
                Button(onClick = {
                    progress = 0f
                    state = UpdateState.Loading(current.release)
                    attempt("Das Laden ging nicht.") {
                        val file = Updates.download(context, current.release) { progress = it }
                        state = UpdateState.Ready(current.release, file)
                        install(file)
                    }
                }) { Text("Laden und installieren") }
            }
            is UpdateState.Loading -> {
                Text("Lade Version ${current.release.name} …")
                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            }
            is UpdateState.Ready -> {
                Text("Version ${current.release.name} ist geladen. Falls Android fragt: Circle das Installieren erlauben, dann nochmals auf «Installieren».")
                Button(onClick = { install(current.file) }) { Text("Installieren") }
            }
            is UpdateState.Failed -> Text(current.message, color = MaterialTheme.colorScheme.error)
            UpdateState.Idle -> Unit
        }
        if (state !is UpdateState.Loading) {
            OutlinedButton(
                enabled = state != UpdateState.Checking,
                onClick = {
                    state = UpdateState.Checking
                    attempt("Die Suche ging nicht.") {
                        state = Updates.newer()?.let { UpdateState.Available(it) } ?: UpdateState.Current
                    }
                },
            ) { Text("Nach Updates suchen") }
        }
    }
}

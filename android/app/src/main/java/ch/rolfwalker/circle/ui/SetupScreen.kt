package ch.rolfwalker.circle.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.tracking.Tracking

private fun Context.appSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
)

@SuppressLint("BatteryLife")
private fun Context.batteryExemption() = startActivity(
    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName")),
)

private val vendorHint: String?
    get() = when (Build.MANUFACTURER.lowercase()) {
        "samsung" -> "Samsung: Einstellungen → Akku → Hintergrundnutzungslimits → «Nie in Standby versetzte Apps» → Circle hinzufügen. Die Bezeichnungen weichen je nach Version leicht ab."
        "oppo", "oneplus", "realme" -> "Oppo: App-Info → Akkunutzung → Hintergrundaktivität erlauben, und «Automatischer Start» einschalten. Die Bezeichnungen weichen je nach Version leicht ab."
        else -> null
    }

@Composable
fun SetupScreen(onDone: () -> Unit) {
    val context = LocalContext.current
    // Counted up whenever the permission state may have changed.
    var revision by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { revision++ }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { revision++ }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .wrapContentSize(Alignment.TopCenter).widthIn(max = 560.dp).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Illustration(R.drawable.art_setup)
        Text("Fast fertig", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Damit dein Standort auch bei gesperrtem Bildschirm aktuell bleibt, braucht Circle diese Freigaben.")

        revision.let {
            val location = Tracking.hasLocation(context)
            Step("1. Standort", "Genauer Standort, während der Nutzung.", location, "Erlauben") {
                request.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            Step(
                "2. Standort immer", "Wähle «Immer zulassen».", Tracking.hasBackgroundLocation(context), "Öffnen",
                enabled = location,
            ) { request.launch(arrayOf(Manifest.permission.ACCESS_BACKGROUND_LOCATION)) }
            Step(
                "3. Körperliche Aktivität", "Erkennt, ob du dich bewegst, und spart so Akku.",
                Tracking.granted(context, Manifest.permission.ACTIVITY_RECOGNITION), "Erlauben",
            ) { request.launch(arrayOf(Manifest.permission.ACTIVITY_RECOGNITION)) }
            if (Build.VERSION.SDK_INT >= 33) {
                Step(
                    "4. Mitteilungen", "Für SOS, Ankunft und Abfahrt, und um zu zeigen, dass dein Standort geteilt wird.",
                    Tracking.granted(context, Manifest.permission.POST_NOTIFICATIONS), "Erlauben",
                ) { request.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) }
            }
            Step(
                "Akku-Optimierung ausschalten", "Sonst beendet Android die Ortung nach einiger Zeit.",
                Tracking.ignoresBatteryOptimizations(context), "Ausschalten",
            ) { context.batteryExemption() }
        }

        vendorHint?.let {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Zusätzlich auf diesem Handy", style = MaterialTheme.typography.titleMedium)
                    Text(it)
                    OutlinedButton(onClick = { context.appSettings() }) { Text("App-Info öffnen") }
                }
            }
        }
        Text("Falls eine Abfrage nicht mehr erscheint, erlaube die Berechtigung in der App-Info.")
        if (vendorHint == null) OutlinedButton(onClick = { context.appSettings() }) { Text("App-Info öffnen") }
        Button(onClick = onDone, enabled = revision >= 0 && Tracking.hasLocation(context), modifier = Modifier.fillMaxWidth()) {
            Text("Fertig")
        }
    }
}

@Composable
private fun Step(title: String, text: String, done: Boolean, action: String, enabled: Boolean = true, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text)
            if (done) {
                Text("✓ Erledigt", color = MaterialTheme.colorScheme.primary)
            } else {
                Button(onClick = onClick, enabled = enabled) { Text(action) }
            }
        }
    }
}

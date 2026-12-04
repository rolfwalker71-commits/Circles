package ch.rolfwalker.circle.ui

import android.os.Build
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ch.rolfwalker.circle.BuildConfig
import ch.rolfwalker.circle.R
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.core.JoinLink
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import kotlinx.coroutines.launch

@Composable
fun JoinScreen(incoming: String?, onConsumed: () -> Unit, onJoined: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<JoinLink?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun offer(value: String) {
        pending = JoinLink.parse(value, allowHttp = BuildConfig.DEBUG)
        error = if (pending == null) "Das ist keine gültige Circle-Einladung." else null
    }

    LaunchedEffect(incoming) {
        if (incoming != null) {
            offer(incoming)
            onConsumed()
        }
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState())
            .wrapContentSize(Alignment.TopCenter).widthIn(max = 480.dp).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Illustration(R.drawable.art_welcome)
        Text("Tritt deinem Kreis bei", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Text("Dafür brauchst du eine Einladung. Den QR-Code erstellt der Verwalter eures Kreises.")
        Button(
            onClick = {
                val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
                GmsBarcodeScanning.getClient(context, options).startScan()
                    .addOnSuccessListener { offer(it.rawValue.orEmpty()) }
                    .addOnFailureListener { error = "Scanner nicht verfügbar: ${it.localizedMessage}" }
            },
            modifier = Modifier.fillMaxWidth(),
        ) { Text("QR-Code scannen") }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("oder Einladungslink einfügen") },
            modifier = Modifier.fillMaxWidth(),
            maxLines = 3,
        )
        OutlinedButton(onClick = { offer(text) }, enabled = text.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
            Text("Link verwenden")
        }
        if (busy) CircularProgressIndicator()
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }

    pending?.let { link ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("Beitreten?") },
            text = { Text("Dein Standort wird an ${link.host} gesendet. Fahre nur fort, wenn du diesem Server vertraust.") },
            confirmButton = {
                TextButton(onClick = {
                    pending = null
                    busy = true
                    error = null
                    scope.launch {
                        runCatching { Api.join(link, "${Build.MANUFACTURER} ${Build.MODEL}".take(80)) }
                            .onSuccess {
                                context.circle.queue.clear()
                                onJoined()
                                context.circle.session.save(Account(link.server, it.token, it.memberId, it.role))
                            }
                            .onFailure { error = "Beitritt fehlgeschlagen: ${it.localizedMessage}" }
                        busy = false
                    }
                }) { Text("Beitreten") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Abbrechen") } },
        )
    }
}

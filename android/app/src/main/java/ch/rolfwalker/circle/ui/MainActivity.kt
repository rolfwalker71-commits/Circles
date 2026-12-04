package ch.rolfwalker.circle.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.tracking.Tracking

class MainActivity : ComponentActivity() {
    private var link = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) link.value = intent?.dataString
        setContent {
            val dark = isSystemInDarkTheme()
            val context = LocalContext.current
            val colors = if (android.os.Build.VERSION.SDK_INT >= 31) {
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            } else {
                if (dark) darkColorScheme() else lightColorScheme()
            }
            MaterialTheme(colorScheme = colors) {
                Surface {
                    val account by circle.session.account.collectAsState()
                    var setupDone by rememberSaveable { mutableStateOf(Tracking.hasLocation(this)) }
                    var showSetup by rememberSaveable { mutableStateOf(false) }
                    val current = account
                    when {
                        current == null -> {
                            setupDone = false
                            JoinScreen(link.value) { link.value = null }
                        }
                        !setupDone || showSetup -> SetupScreen {
                            setupDone = true
                            showSetup = false
                            // Restart so that newly granted permissions take effect.
                            Tracking.stop(this)
                            Tracking.start(this)
                        }
                        else -> MapScreen(current, onSetup = { showSetup = true })
                    }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Tracking.start(this)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        link.value = intent.dataString
    }
}

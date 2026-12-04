package ch.rolfwalker.circle.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.tracking.Tracking

class MainActivity : ComponentActivity() {
    private var link = mutableStateOf<String?>(null)
    private var spot = mutableStateOf<Spot?>(null)

    private fun spotOf(intent: Intent?): Spot? = intent?.takeIf { it.hasExtra(Spot.LAT) }?.let {
        Spot(it.getDoubleExtra(Spot.LAT, 0.0), it.getDoubleExtra(Spot.LON, 0.0), it.getStringExtra(Spot.TITLE).orEmpty())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            link.value = intent?.dataString
            spot.value = spotOf(intent)
        }
        val prefs = getSharedPreferences("settings", Context.MODE_PRIVATE)
        setContent {
            CircleTheme {
                Surface {
                    val account by circle.session.account.collectAsState()
                    var onboarded by remember { mutableStateOf(prefs.getBoolean("onboarded", false)) }
                    // Set after joining until the person has chosen a picture or skipped.
                    var profilePending by remember { mutableStateOf(prefs.getBoolean("profilePending", false)) }
                    var editingProfile by rememberSaveable { mutableStateOf(false) }
                    var setupDone by rememberSaveable { mutableStateOf(Tracking.hasLocation(this)) }
                    var showSetup by rememberSaveable { mutableStateOf(false) }
                    var showSettings by rememberSaveable { mutableStateOf(false) }
                    val current = account
                    if (current == null) showSettings = false
                    // Pages with text and buttons keep a readable width on large screens; the map uses it all.
                    val narrow: @Composable (@Composable () -> Unit) -> Unit = { content ->
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                            Box(Modifier.widthIn(max = 600.dp)) { content() }
                        }
                    }
                    when {
                        current == null && !onboarded && link.value == null -> narrow {
                            Onboarding {
                                prefs.edit().putBoolean("onboarded", true).apply()
                                onboarded = true
                            }
                        }
                        current == null -> narrow { JoinScreen(
                            link.value,
                            // An opened invitation also ends the onboarding; otherwise it would return
                            // as soon as the link is used up and swallow the question to join.
                            onConsumed = {
                                prefs.edit().putBoolean("onboarded", true).apply()
                                onboarded = true
                                link.value = null
                            },
                        ) {
                            prefs.edit().putBoolean("onboarded", true).putBoolean("profilePending", true).apply()
                            onboarded = true
                            profilePending = true
                            setupDone = false
                        } }
                        profilePending || editingProfile -> {
                            BackHandler(editingProfile) { editingProfile = false }
                            narrow { AvatarScreen(current) {
                                prefs.edit().putBoolean("profilePending", false).apply()
                                profilePending = false
                                editingProfile = false
                            } }
                        }
                        !setupDone || showSetup -> {
                            BackHandler(showSetup) { showSetup = false }
                            narrow { SetupScreen {
                                setupDone = true
                                showSetup = false
                                // Restart so that newly granted permissions take effect.
                                Tracking.stop(this)
                                Tracking.start(this)
                            } }
                        }
                        // A tapped notification goes to the map even from here.
                        showSettings && spot.value == null -> {
                            BackHandler { showSettings = false }
                            narrow { SettingsScreen(
                                current,
                                onSetup = { showSetup = true },
                                onProfile = { editingProfile = true },
                                onBack = { showSettings = false },
                            ) }
                        }
                        else -> MapScreen(
                            current,
                            onSettings = { showSettings = true },
                            spot = spot.value,
                            onSpotClosed = { spot.value = null },
                        )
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
        spotOf(intent)?.let { spot.value = it }
    }
}

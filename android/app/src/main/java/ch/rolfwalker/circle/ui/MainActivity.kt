package ch.rolfwalker.circle.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Surface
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) link.value = intent?.dataString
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
                    val current = account
                    when {
                        current == null && !onboarded && link.value == null -> Onboarding {
                            prefs.edit().putBoolean("onboarded", true).apply()
                            onboarded = true
                        }
                        current == null -> JoinScreen(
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
                        }
                        profilePending || editingProfile -> {
                            BackHandler(editingProfile) { editingProfile = false }
                            AvatarScreen(current) {
                                prefs.edit().putBoolean("profilePending", false).apply()
                                profilePending = false
                                editingProfile = false
                            }
                        }
                        !setupDone || showSetup -> {
                            BackHandler(showSetup) { showSetup = false }
                            SetupScreen {
                                setupDone = true
                                showSetup = false
                                // Restart so that newly granted permissions take effect.
                                Tracking.stop(this)
                                Tracking.start(this)
                            }
                        }
                        else -> MapScreen(current, onSetup = { showSetup = true }, onProfile = { editingProfile = true })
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

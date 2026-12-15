package ch.rolfwalker.circle.widget

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.glance.action.ActionParameters
import androidx.lifecycle.lifecycleScope
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Account
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.tracking.here
import ch.rolfwalker.circle.ui.CircleTheme
import ch.rolfwalker.circle.ui.PauseDialog
import ch.rolfwalker.circle.ui.SosDialog
import ch.rolfwalker.circle.ui.TripDialog
import ch.rolfwalker.circle.core.CircleState
import androidx.compose.runtime.LaunchedEffect
import ch.rolfwalker.circle.ui.applyPause
import kotlinx.coroutines.launch

object QuickAction {
    const val CHECKIN = "checkin"
    const val PAUSE = "pause"
    const val SOS = "sos"
    const val TRIP = "trip"
    val key = ActionParameters.Key<String>("action")
}

/** The dialogs behind the widget buttons, shown over the home screen. */
class QuickActionActivity : ComponentActivity() {
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val account = circle.session.account.value ?: return finish()
        val action = intent.getStringExtra(QuickAction.key.name)
        when (action) {
            QuickAction.CHECKIN -> report(account, QuickAction.CHECKIN, "Alle wissen jetzt, dass du angekommen bist.")
            QuickAction.PAUSE -> {
                if (circle.session.paused) {
                    pause(account, 0)
                } else {
                    setContent { CircleTheme { PauseDialog(onPick = { pause(account, it) }, onCancel = ::finish) } }
                }
            }
            QuickAction.SOS -> setContent {
                CircleTheme {
                    var sending by remember { mutableStateOf(false) }
                    if (!sending) {
                        SosDialog(onCancel = ::finish) {
                            sending = true
                            report(account, QuickAction.SOS, "SOS wurde an deinen Kreis gesendet.")
                        }
                    }
                }
            }
            QuickAction.TRIP -> setContent {
                CircleTheme {
                    var circle by remember { mutableStateOf<CircleState?>(null) }
                    // The widget may be tapped while the app process is new: read what the widgets know.
                    LaunchedEffect(Unit) {
                        Widgets.load(applicationContext)
                        circle = Widgets.snapshot.value.circle
                    }
                    circle?.let { state ->
                        TripDialog(
                            account = account,
                            others = state.members.filter { it.id != state.me },
                            routing = state.routing,
                            current = state.members.firstOrNull { it.id == state.me }?.trip,
                            places = state.places,
                            onStart = { request -> trip(account) { Api.startTrip(account, request) } },
                            onEnd = { trip(account) { Api.endTrip(account) } },
                            onCancel = ::finish,
                        )
                    }
                }
            }
            else -> finish()
        }
    }

    private fun trip(account: Account, call: suspend () -> Unit) = once {
        runCatching { call() }
            .onSuccess {
                toast("Gespeichert.")
                Widgets.refresh(applicationContext)
            }
            .onFailure { toast("Nicht gesendet: ${it.localizedMessage ?: "Server nicht erreichbar"}") }
        Widgets.redraw(applicationContext)
    }

    private fun toast(text: String) = Toast.makeText(applicationContext, text, Toast.LENGTH_LONG).show()

    /** Closes the activity only once the server has answered, so that the request is not cut off. */
    private fun once(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            block()
            finish()
        }
    }

    private fun report(account: Account, kind: String, done: String) = once {
        runCatching { Api.report(account, kind, here(applicationContext)) }
            .onSuccess { toast(done) }
            .onFailure { toast("NICHT gesendet: ${it.localizedMessage ?: "Server nicht erreichbar"}") }
    }

    private fun pause(account: Account, minutes: Int) = once {
        runCatching { applyPause(applicationContext, account, minutes) }
            .onSuccess { toast(if (minutes == 0) "Dein Standort wird wieder geteilt." else "Standort pausiert.") }
            .onFailure { toast("Das hat nicht geklappt: ${it.localizedMessage}") }
        Widgets.redraw(applicationContext)
    }
}

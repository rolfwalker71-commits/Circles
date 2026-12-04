package ch.rolfwalker.circle.notify

import android.content.Context
import ch.rolfwalker.circle.CircleApp
import ch.rolfwalker.circle.circle
import ch.rolfwalker.circle.core.Api
import ch.rolfwalker.circle.tracking.Tracking
import ch.rolfwalker.circle.tracking.TrackingService
import ch.rolfwalker.circle.widget.Widgets
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import kotlin.coroutines.resume
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.suspendCancellableCoroutine

object Push {
    /** False if the app was built without the Firebase file. */
    fun available(context: Context): Boolean = FirebaseApp.getApps(context).isNotEmpty()

    /** Tells the own server how to wake this phone. */
    suspend fun register(app: CircleApp, token: String? = null) {
        if (!available(app)) return
        val account = app.session.account.value ?: return
        val current = token ?: suspendCancellableCoroutine { continuation ->
            FirebaseMessaging.getInstance().token.addOnCompleteListener {
                continuation.resume(if (it.isSuccessful) it.result else null)
            }
        } ?: return
        runCatching { Api.setPushToken(account, current) }
    }
}

/** The push message carries no content; it only says that there is something to fetch or to report. */
class PushService : FirebaseMessagingService() {
    override fun onNewToken(token: String) {
        runBlocking { Push.register(circle, token) }
    }

    override fun onMessageReceived(message: RemoteMessage) {
        if (message.data["type"] == "locate") {
            // Somebody asked where this phone is. The running service (or a fresh start, which a push
            // of high priority allows) takes an accurate fix and uploads it. Nothing during a pause.
            if (circle.session.paused) return
            TrackingService.running?.locateNow() ?: Tracking.start(circle)
            return
        }
        runBlocking {
            Notifier.sync(circle)
            Widgets.refresh(circle)
        }
    }
}

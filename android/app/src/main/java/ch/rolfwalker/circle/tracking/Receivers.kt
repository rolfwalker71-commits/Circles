package ch.rolfwalker.circle.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Starting a location service without a visible app requires "always allow".
        if (Tracking.hasBackgroundLocation(context)) Tracking.start(context)
    }
}

class ActivityReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = ActivityTransitionResult.extractResult(intent)?.transitionEvents?.lastOrNull() ?: return
        if (event.activityType != DetectedActivity.STILL) return
        TrackingService.running?.onActivity(still = event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER)
    }
}

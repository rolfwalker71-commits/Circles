package ch.rolfwalker.circle.tracking

import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class Fix(val timeMillis: Long, val lat: Double, val lon: Double, val accuracy: Float, val speed: Float?)

/** Decides between "moving" (frequent, precise fixes) and "still" (rare, battery friendly). */
class MotionDetector(private val stillAfterMillis: Long = 3 * 60_000) {
    var moving = true
        private set
    private var anchor: Fix? = null

    fun onFix(fix: Fix): Boolean {
        val from = anchor
        if (from == null) {
            anchor = fix
            return moving
        }
        val threshold = maxOf(60.0, (from.accuracy + fix.accuracy).toDouble())
        val fast = fix.speed != null && fix.speed > 1.5f && fix.accuracy < 50
        if (fast || distance(from, fix) > threshold) {
            anchor = fix
            moving = true
        } else if (fix.timeMillis - from.timeMillis >= stillAfterMillis) {
            moving = false
        }
        return moving
    }

    /** Hint from the activity recognition of the phone. */
    fun onActivity(still: Boolean) {
        moving = !still
        anchor = null
    }

    companion object {
        /** Great circle distance in metres. */
        fun distance(a: Fix, b: Fix): Double {
            val dLat = Math.toRadians(b.lat - a.lat)
            val dLon = Math.toRadians(b.lon - a.lon)
            val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
            return 2 * 6_371_000 * asin(sqrt(h))
        }
    }
}

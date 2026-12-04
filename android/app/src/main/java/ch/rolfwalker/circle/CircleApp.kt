package ch.rolfwalker.circle

import android.app.Application
import ch.rolfwalker.circle.core.PositionQueue
import ch.rolfwalker.circle.core.Session

class CircleApp : Application() {
    val session by lazy { Session(this) }
    val queue by lazy { PositionQueue(this) }
}

val android.content.Context.circle: CircleApp get() = applicationContext as CircleApp

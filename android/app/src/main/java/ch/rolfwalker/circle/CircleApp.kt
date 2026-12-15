package ch.rolfwalker.circle

import android.app.Application
import ch.rolfwalker.circle.core.PositionQueue
import ch.rolfwalker.circle.core.Session
import ch.rolfwalker.circle.ui.authorizeMapTiles
import ch.rolfwalker.circle.widget.Widgets
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CircleApp : Application() {
    val session by lazy { Session(this) }
    val queue by lazy { PositionQueue(this) }

    override fun onCreate() {
        super.onCreate()
        authorizeMapTiles(this)
        // Joining and leaving must show on the home screen at once.
        CoroutineScope(Dispatchers.Default).launch { session.account.collect { Widgets.redraw(this@CircleApp) } }
    }
}

val android.content.Context.circle: CircleApp get() = applicationContext as CircleApp

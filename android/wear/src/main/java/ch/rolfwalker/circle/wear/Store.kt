package ch.rolfwalker.circle.wear

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import ch.rolfwalker.circle.shared.WatchPaths
import ch.rolfwalker.circle.shared.WatchState
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataItem
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

/** The last state received from the phone, kept on the watch for the app, tile and complication. */
object Store {
    private val json = Json { ignoreUnknownKeys = true }
    val state = MutableStateFlow<WatchState?>(null)

    private fun prefs(context: Context) = context.getSharedPreferences("circle", Context.MODE_PRIVATE)

    private fun decode(text: String?) = text?.let { runCatching { json.decodeFromString<WatchState>(it) }.getOrNull() }

    fun load(context: Context): WatchState? = decode(prefs(context).getString("json", null)).also { state.value = it }

    fun save(context: Context, item: DataItem) {
        val text = DataMapItem.fromDataItem(item).dataMap.getString(WatchPaths.KEY)
        val decoded = decode(text) ?: return
        prefs(context).edit().putString("json", text).apply()
        state.value = decoded
        TileService.getUpdater(context).requestUpdate(CircleTile::class.java)
        ComplicationDataSourceUpdateRequester.create(context, ComponentName(context, CircleComplication::class.java))
            .requestUpdateAll()
    }

    /** Reads what the phone has stored while the watch app was not running. */
    suspend fun sync(context: Context) = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.Builder().scheme("wear").path(WatchPaths.STATE).build()
            val items = Tasks.await(Wearable.getDataClient(context).getDataItems(uri), 3, TimeUnit.SECONDS)
            items.forEach { save(context, it) }
            items.release()
        }
        Unit
    }

    /** Sends a request to the phone. Returns [WatchPaths.OK] or what went wrong. */
    suspend fun ask(context: Context, action: String): String = withTimeoutOrNull(30_000) {
        val node = suspendCancellableCoroutine<String?> { continuation ->
            Wearable.getNodeClient(context).connectedNodes.addOnCompleteListener { task ->
                val nodes = if (task.isSuccessful) task.result else emptyList()
                continuation.resume((nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull())?.id)
            }
        } ?: return@withTimeoutOrNull "Handy nicht verbunden"
        suspendCancellableCoroutine { continuation ->
            Wearable.getMessageClient(context).sendRequest(node, WatchPaths.ACTION, action.toByteArray())
                .addOnCompleteListener {
                    continuation.resume(if (it.isSuccessful) String(it.result) else "Circle am Handy antwortet nicht")
                }
        }
    } ?: "Keine Antwort vom Handy"
}

class DataListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == WatchPaths.STATE }
            .forEach { Store.save(applicationContext, it.dataItem) }
    }
}

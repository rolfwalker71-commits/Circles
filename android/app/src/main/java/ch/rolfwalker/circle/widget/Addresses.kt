package ch.rolfwalker.circle.widget

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import ch.rolfwalker.circle.core.CircleState
import ch.rolfwalker.circle.core.Position
import ch.rolfwalker.circle.core.streetAndTown
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Street and town for the positions shown in widgets, from the phone's geocoder (the same one the
 * address search of the favourites uses). Answers are kept so that each spot is asked only once.
 */
object Addresses {
    private fun prefs(context: Context) = context.getSharedPreferences("addresses", Context.MODE_PRIVATE)

    // About 10 m; the rough/precise distinction changes what is shown.
    private fun key(p: Position) = "%.4f,%.4f,%b".format(Locale.ROOT, p.lat, p.lon, p.accuracy <= 200)

    fun of(context: Context, position: Position): String? = prefs(context).getString(key(position), null)

    fun clear(context: Context) = prefs(context).edit().clear().apply()

    suspend fun resolve(context: Context, state: CircleState) {
        if (!Geocoder.isPresent()) return
        val prefs = prefs(context)
        if (prefs.all.size > 300) prefs.edit().clear().apply()
        state.members.mapNotNull { it.position }.filter { !prefs.contains(key(it)) }.forEach { position ->
            val found = withTimeoutOrNull(5000) { lookup(context, position) } ?: return@forEach
            val text = streetAndTown(
                found.thoroughfare, found.subThoroughfare, found.locality ?: found.subAdminArea, position.accuracy,
            ) ?: return@forEach
            prefs.edit().putString(key(position), text).apply()
        }
    }

    private suspend fun lookup(context: Context, position: Position): Address? {
        val geocoder = Geocoder(context, Locale.forLanguageTag("de-CH"))
        if (Build.VERSION.SDK_INT >= 33) {
            return suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(position.lat, position.lon, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = continuation.resume(addresses.firstOrNull())
                    override fun onError(errorMessage: String?) = continuation.resume(null)
                })
            }
        }
        return withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION")
            runCatching { geocoder.getFromLocation(position.lat, position.lon, 1)?.firstOrNull() }.getOrNull()
        }
    }
}

package ch.rolfwalker.circle.ui

import android.content.Context
import ch.rolfwalker.circle.circle
import org.maplibre.android.MapLibre
import org.maplibre.android.maps.Style
import org.maplibre.android.module.http.HttpRequestUtil

/** Our own dark design: lighter ground and clear roads and names (the ready-made one is nearly black). */
private const val DARK = "asset://map_dark.json"

/** Map designs. TomTom's comes through the own server, which holds the key; it needs a server with routing. */
enum class MapStyle(val label: String, private val light: String, private val dark: String = light) {
    COLOURFUL("Farbig", "https://tiles.openfreemap.org/styles/liberty", DARK),
    CALM("Dezent", "https://tiles.openfreemap.org/styles/positron", DARK),
    SWISSTOPO("Swisstopo", "https://vectortiles.geo.admin.ch/styles/ch.swisstopo.basemap.vt/style.json"),
    AERIAL("Luftbild", "https://vectortiles.geo.admin.ch/styles/ch.swisstopo.imagerybasemap.vt/style.json"),
    TOMTOM("TomTom", "");

    /** The design as MapLibre takes it. Without an account TomTom falls back to the colourful map. */
    fun builder(context: Context, darkMode: Boolean): Style.Builder {
        if (this != TOMTOM) return Style.Builder().fromUri(if (darkMode) dark else light)
        val server = context.circle.session.account.value?.server ?: return COLOURFUL.builder(context, darkMode)
        val look = if (darkMode) "dark" else "light"
        return Style.Builder().fromJson(
            """{"version":8,"sources":{"tomtom":{"type":"raster","tiles":["$server/api/map/$look/{z}/{x}/{y}"],
            "tileSize":256,"maxzoom":22,"attribution":"© TomTom"}},
            "layers":[{"id":"tomtom","type":"raster","source":"tomtom"}]}""",
        )
    }

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

        fun load(context: Context): MapStyle =
            entries.firstOrNull { it.name == prefs(context).getString("mapStyle", null) } ?: COLOURFUL

        fun save(context: Context, style: MapStyle) = prefs(context).edit().putString("mapStyle", style.name).apply()
    }
}

/** MapLibre loads the tiles itself: give it the login for those of the own server, and only for those. */
fun authorizeMapTiles(context: Context) {
    // The request class needs the library set up, or the app dies on start.
    MapLibre.getInstance(context)
    HttpRequestUtil.setOkHttpClient(
        okhttp3.OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val account = context.circle.session.account.value
            val own = account != null && request.url.toString().startsWith("${account.server}/api/map/")
            chain.proceed(if (own) request.newBuilder().header("Authorization", "Bearer ${account!!.token}").build() else request)
        }.build(),
    )
}

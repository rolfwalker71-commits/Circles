package ch.rolfwalker.circle.ui

import android.content.Context

/** Our own dark design: lighter ground and clear roads and names (the ready-made one is nearly black). */
private const val DARK = "asset://map_dark.json"

/** Map designs that need no API key. */
enum class MapStyle(val label: String, private val light: String, private val dark: String = light) {
    COLOURFUL("Farbig", "https://tiles.openfreemap.org/styles/liberty", DARK),
    CALM("Dezent", "https://tiles.openfreemap.org/styles/positron", DARK),
    SWISSTOPO("Swisstopo", "https://vectortiles.geo.admin.ch/styles/ch.swisstopo.basemap.vt/style.json"),
    AERIAL("Luftbild", "https://vectortiles.geo.admin.ch/styles/ch.swisstopo.imagerybasemap.vt/style.json");

    fun url(darkMode: Boolean) = if (darkMode) dark else light

    companion object {
        private fun prefs(context: Context) = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

        fun load(context: Context): MapStyle =
            entries.firstOrNull { it.name == prefs(context).getString("mapStyle", null) } ?: COLOURFUL

        fun save(context: Context, style: MapStyle) = prefs(context).edit().putString("mapStyle", style.name).apply()
    }
}

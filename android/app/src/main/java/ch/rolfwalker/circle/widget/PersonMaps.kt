package ch.rolfwalker.circle.widget

import android.content.Context
import java.io.File

/** The faded maps behind the persons of earlier versions: the widgets no longer draw them, this removes what is left. */
object PersonMaps {
    fun delete(context: Context) {
        File(context.filesDir, "personmaps").deleteRecursively()
        context.getSharedPreferences("personmaps", Context.MODE_PRIVATE).edit().clear().apply()
    }
}

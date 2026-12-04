package ch.rolfwalker.circle.notify

import android.content.Context
import ch.rolfwalker.circle.core.NoticeKind

/** What this phone has switched off. Stays on the phone and survives signing out. */
object Choices {
    private fun prefs(context: Context) = context.getSharedPreferences("notices", Context.MODE_PRIVATE)

    fun off(context: Context): Set<String> = prefs(context).getStringSet("off", null).orEmpty()

    fun set(context: Context, kind: NoticeKind, on: Boolean) {
        val off = off(context).toMutableSet()
        if (on) off.remove(kind.kind) else off.add(kind.kind)
        prefs(context).edit().putStringSet("off", off).apply()
    }
}

package ch.rolfwalker.circle.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class Account(val server: String, val token: String, val memberId: Int, val role: String)

/** Login of this device. Not part of any backup (allowBackup=false). */
class Session(context: Context) {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load())
    val account = state.asStateFlow()

    var lastUpload: Long
        get() = prefs.getLong("lastUpload", 0)
        set(value) = prefs.edit().putLong("lastUpload", value).apply()

    /** End of the pause in epoch milliseconds, 0 if there is none. */
    var pausedUntil: Long
        get() = prefs.getLong("pausedUntil", 0)
        set(value) = prefs.edit().putLong("pausedUntil", value).apply()

    val paused: Boolean get() = pausedUntil > System.currentTimeMillis()

    /** Newest event already shown as a notification. */
    var lastEventId: Int
        get() = prefs.getInt("lastEventId", 0)
        set(value) = prefs.edit().putInt("lastEventId", value).apply()

    /** Last loaded circle as JSON, for the widgets. Removed with the login. */
    var circleCache: String?
        get() = prefs.getString("circle", null)
        set(value) = prefs.edit().putString("circle", value).apply()

    var circleCachedAt: Long
        get() = prefs.getLong("circleAt", 0)
        set(value) = prefs.edit().putLong("circleAt", value).apply()

    private fun load(): Account? {
        val token = prefs.getString("token", null) ?: return null
        return Account(prefs.getString("server", "")!!, token, prefs.getInt("memberId", 0), prefs.getString("role", "member")!!)
    }

    fun save(account: Account) {
        prefs.edit().putString("server", account.server).putString("token", account.token)
            .putInt("memberId", account.memberId).putString("role", account.role).apply()
        state.value = account
    }

    fun clear() {
        prefs.edit().clear().apply()
        state.value = null
    }
}

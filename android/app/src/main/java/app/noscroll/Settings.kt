package app.noscroll

import android.content.Context
import app.noscroll.core.Mode
import app.noscroll.core.TargetApp

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun blocked(app: TargetApp) = prefs.getBoolean("block_${app.name}", false)
    fun setBlocked(app: TargetApp, value: Boolean) = prefs.edit().putBoolean("block_${app.name}", value).apply()

    fun messages(app: TargetApp) = app.hasMessages && prefs.getBoolean("messages_${app.name}", false)
    fun setMessages(app: TargetApp, value: Boolean) = prefs.edit().putBoolean("messages_${app.name}", value).apply()

    fun mode(app: TargetApp) = when {
        !blocked(app) -> Mode.OFF
        messages(app) -> Mode.SCROLL_AND_MESSAGES
        else -> Mode.SCROLL
    }

    /** Accord donné après l'écran d'information sur l'accessibilité. Sans lui, le service ne fait rien. */
    var consent: Boolean
        get() = prefs.getBoolean("consent", false)
        set(value) = prefs.edit().putBoolean("consent", value).apply()
}

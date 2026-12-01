package app.noscroll

import android.content.Context
import app.noscroll.core.Rules
import app.noscroll.core.TargetApp

class Settings(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun blocked(app: TargetApp) = prefs.getBoolean("block_${app.name}", false)
    fun setBlocked(app: TargetApp, value: Boolean) = prefs.edit().putBoolean("block_${app.name}", value).apply()

    fun first(app: TargetApp) = prefs.getBoolean("first_${app.name}", false)
    fun setFirst(app: TargetApp, value: Boolean) = prefs.edit().putBoolean("first_${app.name}", value).apply()

    /** Bloquer aussi les vidéos reçues en message. */
    fun messages(app: TargetApp) = prefs.getBoolean("messages_${app.name}", true)
    fun setMessages(app: TargetApp, value: Boolean) = prefs.edit().putBoolean("messages_${app.name}", value).apply()

    fun rules(app: TargetApp) = Rules(
        blocked = blocked(app),
        allowFirst = first(app),
        allowReceived = app.hasMessages && !messages(app),
    )

    /**
     * Accord donné après l'écran d'information sur l'accessibilité. Sans lui, le service ne fait rien.
     * Le numéro change quand l'information change : ici, transmission des touchers.
     */
    var consent: Boolean
        get() = prefs.getBoolean("consent_3", false)
        set(value) = prefs.edit().putBoolean("consent_3", value).apply()
}

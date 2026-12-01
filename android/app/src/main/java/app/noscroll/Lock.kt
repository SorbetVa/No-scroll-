package app.noscroll

import android.content.Context
import android.os.SystemClock
import android.provider.Settings.Global
import app.noscroll.core.Countdown
import app.noscroll.core.Now

/** Engagement temporaire : tant qu'il court, on peut bloquer plus mais pas moins. Toujours annulable. */
class Lock(private val context: Context) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    fun start(duration: Long) {
        prefs.edit().clear().apply()
        save(Countdown.start(duration, now()))
    }

    /** Millisecondes restantes, 0 si rien n'est verrouillé. */
    fun remaining(): Long {
        val c = load() ?: return 0
        val now = now()
        val left = c.remaining(now)
        if (left == 0L) stop() else if (c.boot != now.boot) save(c.anchored(now))
        return left
    }

    val locked get() = remaining() > 0

    fun stop() = prefs.edit().clear().apply()

    private fun save(c: Countdown) =
        prefs.edit().putString("lock", "${c.endWall},${c.endElapsed},${c.boot},${c.duration}").apply()

    private fun load(): Countdown? {
        val p = prefs.getString("lock", null)?.split(',')?.map { it.toLongOrNull() ?: return null } ?: return null
        return if (p.size == 4) Countdown(p[0], p[1], p[2].toInt(), p[3]) else null
    }

    private fun now() = Now(
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
        Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0),
    )

    companion object {
        const val HOUR_MS = 3_600_000L
    }
}

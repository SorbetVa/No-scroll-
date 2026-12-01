package app.noscroll

import android.content.Context
import android.os.SystemClock
import android.provider.Settings.Global
import android.util.Base64
import app.noscroll.core.Countdown
import app.noscroll.core.Now
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Verrou temporaire : tant qu'il court, on peut bloquer plus mais pas moins.
 * Il se lève à la fin, avec le code, ou après une attente si le code est oublié.
 */
class Lock(private val context: Context) {
    private val prefs = context.getSharedPreferences("lock", Context.MODE_PRIVATE)

    fun start(duration: Long, code: String) {
        val salt = ByteArray(16).also(SecureRandom()::nextBytes)
        prefs.edit().clear()
            .putString("salt", encode(salt))
            .putString("hash", encode(hash(code, salt)))
            .apply()
        save("lock", Countdown.start(duration, now()))
    }

    /** Millisecondes restantes, 0 si rien n'est verrouillé. */
    fun remaining(): Long {
        if (recovering() && left("recovery") == 0L) clear()
        val left = left("lock")
        if (left == 0L && prefs.contains("lock")) clear()
        return left
    }

    val locked get() = remaining() > 0

    /** Vrai si le code est bon : le verrou est alors levé. */
    fun unlock(code: String): Boolean {
        if (retryIn() > 0) return false
        val salt = decode(prefs.getString("salt", null) ?: return false)
        val expected = decode(prefs.getString("hash", null) ?: return false)
        if (MessageDigest.isEqual(hash(code, salt), expected)) {
            clear()
            return true
        }
        val failures = prefs.getInt("failures", 0) + 1
        prefs.edit().putInt("failures", failures % MAX_FAILURES).apply()
        if (failures >= MAX_FAILURES) save("retry", Countdown.start(RETRY_MS, now()))
        return false
    }

    fun retryIn() = left("retry")

    fun recovering() = prefs.contains("recovery")
    fun recoveryRemaining() = left("recovery")
    fun startRecovery() = save("recovery", Countdown.start(RECOVERY_MS, now()))
    fun cancelRecovery() = prefs.edit().remove("recovery").apply()

    private fun clear() = prefs.edit().clear().apply()

    private fun left(key: String): Long {
        val c = load(key) ?: return 0
        val now = now()
        if (c.boot != now.boot) save(key, c.anchored(now))
        return c.remaining(now)
    }

    private fun save(key: String, c: Countdown) =
        prefs.edit().putString(key, "${c.endWall},${c.endElapsed},${c.boot},${c.duration}").apply()

    private fun load(key: String): Countdown? {
        val p = prefs.getString(key, null)?.split(',')?.map { it.toLongOrNull() ?: return null } ?: return null
        return if (p.size == 4) Countdown(p[0], p[1], p[2].toInt(), p[3]) else null
    }

    private fun now() = Now(
        System.currentTimeMillis(),
        SystemClock.elapsedRealtime(),
        Global.getInt(context.contentResolver, Global.BOOT_COUNT, 0),
    )

    private fun hash(code: String, salt: ByteArray): ByteArray =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(code.toCharArray(), salt, 20_000, 256)).encoded

    private fun encode(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun decode(s: String) = Base64.decode(s, Base64.NO_WRAP)

    companion object {
        const val HOUR_MS = 3_600_000L
        const val RECOVERY_MS = HOUR_MS / 2
        const val RETRY_MS = 5 * 60_000L
        const val MAX_FAILURES = 5
        const val MIN_CODE = 4
    }
}

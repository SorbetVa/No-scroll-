package app.noscroll

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
import android.provider.Settings.Secure
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import app.noscroll.core.TargetApp
import app.noscroll.service.BlockerService

class MainActivity : Activity() {
    private lateinit var settings: Settings
    private lateinit var lock: Lock
    private val handler = Handler(Looper.getMainLooper())
    private val tick = Runnable { refreshLock() }
    private val smooth = PathInterpolator(0.2f, 0f, 0f, 1f)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(this)
        lock = Lock(this)
        setContentView(R.layout.main)
        // Affichage bord à bord imposé depuis Android 15.
        findViewById<View>(R.id.scroll).setOnApplyWindowInsetsListener { v, insets ->
            @Suppress("DEPRECATION")
            v.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom,
            )
            insets
        }
        val list = findViewById<LinearLayout>(R.id.apps)
        TargetApp.entries.forEach { addRow(list, it) }
        findViewById<View>(R.id.enable).setOnClickListener { requestService() }
        onClick(R.id.lock_1h) { askNewCode(Lock.HOUR_MS) }
        onClick(R.id.lock_24h) { askNewCode(24 * Lock.HOUR_MS) }
        onClick(R.id.lock_7d) { askNewCode(7 * 24 * Lock.HOUR_MS) }
        onClick(R.id.unlock) { confirmUnlock() }
        onClick(R.id.cancel_recovery) { lock.cancelRecovery(); refreshLock() }
        link(R.id.coffee, BuildConfig.COFFEE_URL)
        link(R.id.privacy, BuildConfig.PRIVACY_URL)
        if (savedInstanceState == null && ValueAnimator.areAnimatorsEnabled()) intro()
    }

    override fun onResume() {
        super.onResume()
        refreshNeed()
        refreshLock()
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    private fun onClick(id: Int, action: () -> Unit) = findViewById<View>(id).setOnClickListener { action() }

    /** Logo au centre, trait qui barre le défilement, puis le logo rejoint l'en-tête et le menu apparaît. */
    private fun intro() {
        val logo = findViewById<LogoView>(R.id.logo)
        val content = findViewById<ViewGroup>(R.id.content)
        val others = (0 until content.childCount).map(content::getChildAt).filter { it !== logo }
        others.forEach { it.alpha = 0f }
        logo.alpha = 0f
        logo.post {
            val window = window.decorView
            val place = IntArray(2).also(logo::getLocationInWindow)
            logo.translationY = window.height / 2f - (place[1] + logo.height / 2f)
            logo.scaleX = 1.8f
            logo.scaleY = 1.8f
            logo.animate().alpha(1f).setDuration(250).start()
            logo.play {
                logo.animate().translationY(0f).scaleX(1f).scaleY(1f)
                    .setStartDelay(150).setDuration(600).setInterpolator(smooth).start()
                others.forEachIndexed { i, v ->
                    v.translationY = 60f
                    v.animate().alpha(1f).translationY(0f)
                        .setStartDelay(350L + 70 * i).setDuration(450).setInterpolator(smooth).start()
                }
            }
        }
    }

    private fun addRow(list: LinearLayout, app: TargetApp) {
        val row = LayoutInflater.from(this).inflate(R.layout.app_row, list, false)
        val name = row.findViewById<TextView>(R.id.name)
        val state = row.findViewById<TextView>(R.id.state)
        val block = row.findViewById<Switch>(R.id.block)
        val first = row.findViewById<Switch>(R.id.first)
        val messages = row.findViewById<Switch>(R.id.messages)
        val density = resources.displayMetrics.density
        val card = GradientDrawable().apply { cornerRadius = 24 * density }
        row.background = card

        // 0 = carte noire (libre), 1 = carte blanche (bloquée)
        fun paint(f: Float) {
            val mix = ArgbEvaluator()
            fun c(from: Int, to: Int) = mix.evaluate(f, from, to) as Int
            card.setColor(c(Color.BLACK, Color.WHITE))
            card.setStroke((1.5f * density).toInt(), c(Color.rgb(70, 70, 70), Color.WHITE))
            name.setTextColor(c(Color.WHITE, Color.BLACK))
            state.setTextColor(c(Color.rgb(166, 166, 166), Color.rgb(64, 64, 64)))
        }

        fun update(on: Boolean, animate: Boolean) {
            state.setText(if (on) R.string.blocked else R.string.free)
            first.visibility = if (on) View.VISIBLE else View.GONE
            messages.visibility = if (on && app.hasMessages) View.VISIBLE else View.GONE
            if (!animate) return paint(if (on) 1f else 0f)
            ValueAnimator.ofFloat(if (on) 0f else 1f, if (on) 1f else 0f).apply {
                duration = 280
                interpolator = smooth
                addUpdateListener { paint(it.animatedValue as Float) }
                start()
            }
        }

        name.setText(
            when (app) {
                TargetApp.INSTAGRAM -> R.string.app_instagram
                TargetApp.TIKTOK -> R.string.app_tiktok
                TargetApp.YOUTUBE -> R.string.app_youtube
                TargetApp.FACEBOOK -> R.string.app_facebook
            },
        )
        block.contentDescription = name.text
        block.isChecked = settings.blocked(app)
        first.isChecked = settings.first(app)
        messages.isChecked = settings.messages(app)
        update(block.isChecked, animate = false)
        block.setOnCheckedChangeListener { v, on ->
            if (on == settings.blocked(app)) return@setOnCheckedChangeListener
            if (!on && refuse(block, true)) return@setOnCheckedChangeListener
            v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            settings.setBlocked(app, on)
            update(on, animate = true)
            refreshNeed()
            if (on && !active()) requestService()
        }
        first.setOnCheckedChangeListener { _, on ->
            if (!(on && !settings.first(app) && refuse(first, false))) settings.setFirst(app, on)
        }
        messages.setOnCheckedChangeListener { _, on ->
            if (!(!on && settings.messages(app) && refuse(messages, true))) settings.setMessages(app, on)
        }
        row.findViewById<View>(R.id.main_row).setOnClickListener { block.toggle() }
        list.addView(row)
    }

    /** Verrou en cours : remet l'interrupteur en place et renvoie vrai. */
    private fun refuse(switch: Switch, previous: Boolean): Boolean {
        if (!lock.locked) return false
        switch.isChecked = previous
        toast(getString(R.string.locked_toast))
        return true
    }

    private fun refreshLock() {
        handler.removeCallbacks(tick)
        val left = lock.remaining()
        val locked = left > 0
        val recovering = locked && lock.recovering()
        findViewById<TextView>(R.id.lock_title).setText(if (locked) R.string.locked_title else R.string.lock_title)
        findViewById<TextView>(R.id.lock_time).text = clock(left)
        findViewById<TextView>(R.id.lock_text).text = when {
            recovering -> getString(R.string.forgot_wait, clock(lock.recoveryRemaining()))
            locked -> getString(R.string.locked_text)
            else -> getString(R.string.lock_text)
        }
        show(R.id.lock_time, locked)
        show(R.id.durations, !locked)
        show(R.id.unlock, locked)
        show(R.id.cancel_recovery, recovering)
        if (locked) handler.postDelayed(tick, 1000)
    }

    private fun show(id: Int, visible: Boolean) {
        val target = if (visible) View.VISIBLE else View.GONE
        findViewById<View>(id).let { if (it.visibility != target) it.visibility = target }
    }

    private fun clock(ms: Long) = DateUtils.formatElapsedTime((ms + 999) / 1000)

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun askNewCode(duration: Long) = codeDialog(R.string.code_new, R.string.code_lock, confirm = true) { code, again ->
        when {
            code.text.length < Lock.MIN_CODE -> { code.error = getString(R.string.code_short); false }
            code.text.toString() != again.text.toString() -> { again.error = getString(R.string.code_diff); false }
            else -> {
                lock.start(duration, code.text.toString())
                refreshLock()
                if (!active()) requestService()
                true
            }
        }
    }

    private fun confirmUnlock() {
        AlertDialog.Builder(this)
            .setTitle(R.string.sure_title)
            .setMessage(R.string.sure_text)
            .setPositiveButton(R.string.sure_stay, null)
            .setNegativeButton(R.string.sure_yes) { _, _ -> askCode() }
            .show()
    }

    private fun askCode() = codeDialog(R.string.code_enter, R.string.sure_yes, confirm = false, forgot = true) { code, _ ->
        val done = !lock.locked || lock.unlock(code.text.toString())
        if (done) refreshLock() else code.error = lock.retryIn().let { wait ->
            if (wait > 0) getString(R.string.code_wait, clock(wait)) else getString(R.string.code_wrong)
        }
        done
    }

    private fun confirmRecovery() {
        AlertDialog.Builder(this)
            .setTitle(R.string.forgot_title)
            .setMessage(R.string.forgot_text)
            .setPositiveButton(R.string.forgot_start) { _, _ ->
                if (lock.locked && !lock.recovering()) lock.startRecovery()
                refreshLock()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun codeDialog(title: Int, action: Int, confirm: Boolean, forgot: Boolean = false, submit: (EditText, EditText) -> Boolean) {
        val view = LayoutInflater.from(this).inflate(R.layout.code_dialog, null)
        val code = view.findViewById<EditText>(R.id.code)
        val again = view.findViewById<EditText>(R.id.code_again)
        again.visibility = if (confirm) View.VISIBLE else View.GONE
        val builder = AlertDialog.Builder(this).setTitle(title).setView(view)
            .setPositiveButton(action, null)
            .setNegativeButton(R.string.cancel, null)
        if (forgot) builder.setNeutralButton(R.string.forgot) { _, _ -> confirmRecovery() }
        val dialog = builder.create()
        dialog.setOnShowListener {
            // Posé ici pour que la fenêtre reste ouverte si le code est refusé.
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener { if (submit(code, again)) dialog.dismiss() }
            code.requestFocus()
        }
        dialog.show()
    }

    private fun refreshNeed() {
        val wanted = TargetApp.entries.any(settings::blocked)
        findViewById<View>(R.id.need).visibility = if (wanted && !active()) View.VISIBLE else View.GONE
    }

    private fun requestService() = if (settings.consent) openAccessibility() else askConsent()

    /** Information préalable et accord explicite exigés par Google Play. */
    private fun askConsent() {
        AlertDialog.Builder(this)
            .setTitle(R.string.consent_title)
            .setMessage(R.string.consent_text)
            .setNegativeButton(R.string.consent_no, null)
            .setPositiveButton(R.string.consent_yes) { _, _ ->
                settings.consent = true
                refreshNeed()
                if (!active()) openAccessibility()
            }
            .show()
    }

    private fun openAccessibility() = startActivity(Intent(ACTION_ACCESSIBILITY_SETTINGS))

    private fun active(): Boolean {
        val mine = ComponentName(this, BlockerService::class.java)
        return settings.consent && Secure.getString(contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    private fun link(viewId: Int, url: String) {
        val button = findViewById<View>(viewId)
        if (url.isEmpty()) {
            button.visibility = View.GONE
            return
        }
        button.setOnClickListener {
            try {
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            } catch (_: ActivityNotFoundException) {
                Toast.makeText(this, url, Toast.LENGTH_LONG).show()
            }
        }
    }
}

package app.noscroll

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS
import android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS
import android.provider.Settings.Secure
import android.text.format.DateUtils
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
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
    private var triedToEnable = false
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
        onClick(R.id.grey, ::showGreyHelp)
        onClick(R.id.lock_1h) { askLock(R.string.d_1h, 1) }
        onClick(R.id.lock_24h) { askLock(R.string.d_24h, 24) }
        onClick(R.id.lock_7d) { askLock(R.string.d_7d, 7 * 24) }
        findViewById<HoldButton>(R.id.unlock).onHeld = ::confirmUnlock
        onClick(R.id.chibi, ::showCoffee)
        link(findViewById(R.id.privacy), BuildConfig.PRIVACY_URL)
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
        val others = (0 until content.childCount).map(content::getChildAt).filter { it !is FrameLayout } + findViewById<View>(R.id.chibi)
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
        findViewById<TextView>(R.id.lock_title).setText(if (locked) R.string.locked_title else R.string.lock_title)
        findViewById<TextView>(R.id.lock_time).text = clock(left)
        findViewById<TextView>(R.id.lock_text).setText(if (locked) R.string.locked_text else R.string.lock_text)
        show(R.id.lock_time, locked)
        show(R.id.durations, !locked)
        show(R.id.unlock, locked)
        if (locked) handler.postDelayed(tick, 1000)
    }

    private fun show(id: Int, visible: Boolean) {
        val target = if (visible) View.VISIBLE else View.GONE
        findViewById<View>(id).let { if (it.visibility != target) it.visibility = target }
    }

    private fun clock(ms: Long) = DateUtils.formatElapsedTime((ms + 999) / 1000)

    private fun toast(text: String) = Toast.makeText(this, text, Toast.LENGTH_SHORT).show()

    private fun askLock(label: Int, hours: Int) {
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.lock_ask, getString(label)))
            .setMessage(R.string.lock_ask_text)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.lock_yes) { _, _ ->
                lock.start(hours * Lock.HOUR_MS)
                refreshLock()
                if (!active()) requestService()
            }
            .show()
    }

    private fun confirmUnlock() {
        val left = lock.remaining()
        if (left == 0L) return refreshLock()
        AlertDialog.Builder(this)
            .setTitle(R.string.sure_title)
            .setMessage(getString(R.string.sure_text, clock(left)))
            .setPositiveButton(R.string.sure_stay, null)
            .setNegativeButton(R.string.sure_yes) { _, _ ->
                lock.stop()
                refreshLock()
            }
            .show()
    }

    private fun refreshNeed() {
        val wanted = TargetApp.entries.any(settings::blocked)
        findViewById<View>(R.id.need).visibility = if (wanted && !active()) View.VISIBLE else View.GONE
        show(R.id.grey, triedToEnable && Build.VERSION.SDK_INT >= 33)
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

    private fun openAccessibility() {
        triedToEnable = true
        BlockerService.returnToApp = true
        // Place NoScroll en évidence dans la liste, sur les téléphones qui le permettent.
        val mine = ComponentName(this, BlockerService::class.java).flattenToString()
        val key = ":settings:fragment_args_key"
        startActivity(
            Intent(ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(key, mine)
                .putExtra(":settings:show_fragment_args", Bundle().apply { putString(key, mine) }),
        )
    }

    /** Android 13+ grise l'accessibilité des applis installées hors du Play Store. */
    private fun showGreyHelp() {
        AlertDialog.Builder(this)
            .setTitle(R.string.grey_button)
            .setMessage(R.string.grey_text)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                startActivity(Intent(ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
            }
            .show()
    }

    private fun active(): Boolean {
        val mine = ComponentName(this, BlockerService::class.java)
        return settings.consent && Secure.getString(contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
            .split(':').any { ComponentName.unflattenFromString(it) == mine }
    }

    private fun showCoffee() {
        val view = LayoutInflater.from(this).inflate(R.layout.coffee, null)
        link(view.findViewById(R.id.coffee), BuildConfig.COFFEE_URL)
        val dialog = AlertDialog.Builder(this).setView(view).create()
        // Les coins arrondis sont ceux de la carte.
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.show()
    }

    private fun link(button: View, url: String) {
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

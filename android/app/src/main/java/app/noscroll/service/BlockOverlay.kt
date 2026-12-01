package app.noscroll.service

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Button
import app.noscroll.LogoView
import app.noscroll.R
import app.noscroll.core.Box

/** Ce qu'on pose sur la vidéo : un voile opaque, ou un bouclier transparent qui arrête les glissements. */
class BlockOverlay(
    private val service: AccessibilityService,
    onLeave: () -> Unit,
    private val onTap: (x: Int, y: Int, long: Boolean) -> Unit,
) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)

    // Prendre le focus audio met la vidéo en pause sous le voile.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .build()

    // Préparés d'avance : rien à construire au moment de bloquer.
    private val veil = LayoutInflater.from(service).inflate(R.layout.overlay, null).apply {
        findViewById<Button>(R.id.leave).setOnClickListener { onLeave() }
    }
    private val shield = View(service).apply {
        val gestures = GestureDetector(
            service,
            object : GestureDetector.SimpleOnGestureListener() {
                override fun onDown(e: MotionEvent) = true

                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    if (passing) return true
                    onTap(e.rawX.toInt(), e.rawY.toInt(), false)
                    return true
                }

                override fun onLongPress(e: MotionEvent) {
                    if (!passing) onTap(e.rawX.toInt(), e.rawY.toInt(), true)
                }

                override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
                    performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    return true
                }
            },
        )
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        setOnTouchListener { _, e -> gestures.onTouchEvent(e); true }
    }
    private var passing = false
    private var view: View? = null
    private var shown: Box? = null

    /** [quitApp] : nom de l'appli si « retour » n'y a pas de sens, sinon null. */
    fun veil(box: Box, quitApp: String?) {
        veil.findViewById<Button>(R.id.leave).text =
            if (quitApp == null) service.getString(R.string.leave) else service.getString(R.string.leave_app, quitApp)
        if (!place(veil, box, "NoScrollVeil", PixelFormat.OPAQUE)) return
        if (ValueAnimator.areAnimatorsEnabled()) veil.findViewById<LogoView>(R.id.logo).play()
        audio.requestAudioFocus(focus)
    }

    fun shield(box: Box) {
        place(shield, box, "NoScrollShield", PixelFormat.TRANSLUCENT)
    }

    /** Rend le bouclier perméable, le temps de rejouer un toucher. */
    fun letThrough(through: Boolean) {
        passing = through
        if (view !== shield) return
        val params = shield.layoutParams as LayoutParams
        params.flags = if (through) params.flags or LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        wm.updateViewLayout(shield, params)
    }

    /** Vrai si la vue vient d'apparaître. */
    private fun place(target: View, box: Box, name: String, format: Int): Boolean {
        val same = view === target
        if (same && shown == box) return false
        if (box.width <= 0 || box.height <= 0) {
            hide()
            return false
        }
        val params = LayoutParams(
            box.width, box.height,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            format,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = box.left
            y = box.top
            title = name
        }
        shown = box
        if (same) {
            wm.updateViewLayout(target, params)
            return false
        }
        val previous = view
        wm.addView(target, params)
        view = target
        // Retiré après coup : pas d'instant sans protection.
        if (previous != null) remove(previous)
        return true
    }

    fun hide() {
        val v = view ?: return
        view = null
        shown = null
        remove(v)
    }

    private fun remove(v: View) {
        wm.removeViewImmediate(v)
        if (v === veil) audio.abandonAudioFocusRequest(focus)
    }
}

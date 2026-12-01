package app.noscroll.service

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.graphics.PixelFormat
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.Button
import app.noscroll.LogoView
import app.noscroll.R
import app.noscroll.core.Box

/** Voile posé sur la zone de vidéo : il intercepte le toucher, donc le défilement. */
class BlockOverlay(private val service: AccessibilityService, onLeave: () -> Unit) {
    private val wm = service.getSystemService(WindowManager::class.java)
    private val audio = service.getSystemService(AudioManager::class.java)
    // Prendre le focus audio met la vidéo en pause sous le voile.
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
        .build()
    // Préparé d'avance : rien à construire au moment de bloquer.
    private val veil = LayoutInflater.from(service).inflate(R.layout.overlay, null).apply {
        findViewById<Button>(R.id.leave).setOnClickListener { onLeave() }
    }
    private var view: View? = null
    private var shown: Box? = null

    fun show(box: Box) {
        val current = view
        if (current != null && shown == box) return
        val params = LayoutParams(
            box.width, box.height,
            LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = box.left
            y = box.top
            title = "NoScrollVeil"
        }
        if (current != null) {
            wm.updateViewLayout(current, params)
        } else {
            wm.addView(veil, params)
            if (ValueAnimator.areAnimatorsEnabled()) veil.findViewById<LogoView>(R.id.logo).play()
            view = veil
            audio.requestAudioFocus(focus)
        }
        shown = box
    }

    fun hide() {
        val v = view ?: return
        wm.removeViewImmediate(v)
        audio.abandonAudioFocusRequest(focus)
        view = null
        shown = null
    }
}

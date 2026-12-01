package app.noscroll

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.animation.LinearInterpolator
import android.widget.TextView

/** Bouton à maintenir : il se remplit de blanc, et relâcher trop tôt annule. */
class HoldButton(context: Context, attrs: AttributeSet?) : TextView(context, attrs) {
    /** Appelé au bout de [HOLD_MS], ou au clic depuis un lecteur d'écran, qui ne peut pas maintenir. */
    var onHeld: () -> Unit = {}

    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val shape = Path()
    private var progress = 0f
    private var pressing = false
    private var animator: ValueAnimator? = null

    // La durée est comptée à part : l'animation peut être désactivée dans les réglages du téléphone.
    private val done = Runnable {
        if (!pressing) return@Runnable
        release()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onHeld()
    }

    init {
        gravity = Gravity.CENTER
        isClickable = true
        setText(R.string.hold)
        setTextColor(Color.WHITE)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        line.strokeWidth = 1.5f * resources.displayMetrics.density
        val inset = line.strokeWidth / 2
        shape.reset()
        shape.addRoundRect(inset, inset, w - inset, h - inset, h / 2f, h / 2f, Path.Direction.CW)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawPath(shape, line)
        val edge = width * progress
        canvas.save()
        canvas.clipPath(shape)
        canvas.drawRect(0f, 0f, edge, height.toFloat(), fill)
        canvas.restore()
        // Texte noir sur la partie remplie, blanc ailleurs.
        canvas.save()
        canvas.clipRect(edge, 0f, width.toFloat(), height.toFloat())
        super.onDraw(canvas)
        canvas.restore()
        if (edge <= 0f) return
        canvas.save()
        canvas.clipRect(0f, 0f, edge, height.toFloat())
        canvas.translate(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
        layout?.let { l ->
            val old = l.paint.color
            l.paint.color = Color.BLACK
            l.draw(canvas)
            l.paint.color = old
        }
        canvas.restore()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> press()
            MotionEvent.ACTION_MOVE ->
                if (event.x < 0 || event.y < 0 || event.x > width || event.y > height) release()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        onHeld()
        return true
    }

    private fun press() {
        parent.requestDisallowInterceptTouchEvent(true)
        pressing = true
        setText(R.string.holding)
        animateTo(1f, HOLD_MS)
        postDelayed(done, HOLD_MS)
    }

    private fun release() {
        if (!pressing) return
        pressing = false
        removeCallbacks(done)
        setText(R.string.hold)
        animateTo(0f, 250)
    }

    private fun animateTo(target: Float, time: Long) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = time
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        release()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val HOLD_MS = 3000L
    }
}

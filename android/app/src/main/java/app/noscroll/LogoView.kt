package app.noscroll

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.util.FloatProperty
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.PathInterpolator

/** Molette de défilement barrée d'un trait blanc. Mêmes coordonnées (sur 108) que ic_fg.xml. */
class LogoView(context: Context, attrs: AttributeSet?) : View(context, attrs) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val wheel = Path().apply { addRoundRect(39f, 28f, 69f, 80f, 15f, 15f, Path.Direction.CW) }
    private val chevrons = Path().apply {
        moveTo(48.5f, 41f); lineTo(54f, 35.5f); lineTo(59.5f, 41f)
        moveTo(48.5f, 67f); lineTo(54f, 72.5f); lineTo(59.5f, 67f)
    }
    private var shift = 0f
    private var slash = 1f

    override fun onDraw(canvas: Canvas) {
        val scale = width / VISIBLE
        canvas.scale(scale, scale)
        canvas.translate((VISIBLE - 108f) / 2, (VISIBLE - 108f) / 2)
        stroke(Color.WHITE, 3f)
        canvas.drawPath(wheel, paint)
        canvas.save()
        canvas.clipPath(wheel)
        canvas.translate(0f, shift)
        canvas.drawPath(chevrons, paint)
        canvas.restore()
        if (slash > 0f) {
            val end = 33f + 42f * slash
            stroke(Color.BLACK, 9f)
            canvas.drawLine(33f, 33f, end, end, paint)
            stroke(Color.WHITE, 3.5f)
            canvas.drawLine(33f, 33f, end, end, paint)
        }
    }

    private fun stroke(color: Int, width: Float) {
        paint.color = color
        paint.strokeWidth = width
    }

    /** Le défilement s'emballe, puis le trait l'arrête net. */
    fun play(onEnd: () -> Unit = {}) {
        slash = 0f
        val scroll = ObjectAnimator.ofFloat(this, SHIFT, 0f, -12f, 10f, -8f, 0f).apply {
            duration = 850
            interpolator = AccelerateDecelerateInterpolator()
        }
        val strike = ObjectAnimator.ofFloat(this, SLASH, 0f, 1f).apply {
            duration = 380
            interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
        }
        AnimatorSet().apply {
            playSequentially(scroll, strike)
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = onEnd()
            })
            start()
        }
    }

    private companion object {
        const val VISIBLE = 60f
        val SHIFT = property({ shift }, { shift = it })
        val SLASH = property({ slash }, { slash = it })

        fun property(get: LogoView.() -> Float, set: LogoView.(Float) -> Unit) =
            object : FloatProperty<LogoView>("logo") {
                override fun get(view: LogoView) = view.get()
                override fun setValue(view: LogoView, value: Float) {
                    view.set(value)
                    view.invalidate()
                }
            }
    }
}

package com.relapse.fingerlock.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.animation.doOnEnd
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * Purely visual fingerprint indicator (glow ring, ridges, scan line, red shake, green check).
 * It is NOT a sensor: touching it never authenticates anyone. The real fingerprint is read by Android.
 */
class FingerprintScannerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    enum class Mode { IDLE, SCANNING, ERROR, SUCCESS }

    private val density = resources.displayMetrics.density
    private val accent = 0xFF4DA3FF.toInt()
    private val errorColor = 0xFFFF4D5E.toInt()
    private val okColor = 0xFF35E08A.toInt()

    private var mode = Mode.IDLE
    private var color = accent
    private var phase = 0f           // 0..1, loops forever while attached
    private var scanPos = 0f         // 0..1, smooth ping-pong
    private var successProgress = 0f // 0..1, draws the check mark
    private var shake = 0f           // 1..0, decaying horizontal shake after a wrong finger

    private var colorAnimator: ValueAnimator? = null
    private var successAnimator: ValueAnimator? = null
    private var shakeAnimator: ValueAnimator? = null

    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = okColor
    }
    private val rect = RectF()
    private val clipPath = Path()
    private val checkPath = Path()
    private val checkSegment = Path()

    private val loopAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2600
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            phase = it.animatedValue as Float
            scanPos = 0.5f * (1f + sin(phase * 2f * PI.toFloat() - PI.toFloat() / 2f))
            invalidate()
        }
    }

    fun setMode(newMode: Mode) {
        if (newMode == mode) return
        mode = newMode
        animateColorTo(baseColor())
        successAnimator?.cancel()
        if (mode == Mode.SUCCESS) {
            successAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 520
                addUpdateListener { successProgress = it.animatedValue as Float; invalidate() }
                start()
            }
        } else {
            successProgress = 0f
        }
        invalidate()
    }

    /** Short red flash + shake for a rejected fingerprint. The previous mode is restored afterwards. */
    fun flashError() {
        animateColorTo(errorColor)
        shakeAnimator?.cancel()
        shakeAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 480
            addUpdateListener { shake = it.animatedValue as Float; invalidate() }
            doOnEnd {
                shake = 0f
                if (mode != Mode.ERROR) animateColorTo(baseColor())
                invalidate()
            }
            start()
        }
    }

    private fun baseColor(): Int = when (mode) {
        Mode.ERROR -> errorColor
        Mode.SUCCESS -> okColor
        else -> accent
    }

    private fun animateColorTo(target: Int) {
        colorAnimator?.cancel()
        colorAnimator = ValueAnimator.ofObject(ArgbEvaluator(), color, target).apply {
            duration = 260
            addUpdateListener { color = it.animatedValue as Int; invalidate() }
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!loopAnimator.isStarted) loopAnimator.start()
    }

    override fun onDetachedFromWindow() {
        loopAnimator.cancel()
        colorAnimator?.cancel()
        successAnimator?.cancel()
        shakeAnimator?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val desired = (200 * density).toInt()
        val size = min(resolveSize(desired, widthMeasureSpec), resolveSize(desired, heightMeasureSpec))
        setMeasuredDimension(size, size)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f
        val cy = height / 2f
        val r = min(width, height) / 2f - 14f * density
        if (r <= 0f) return
        val twoPi = 2f * PI.toFloat()
        val breathe = 0.5f + 0.5f * sin(phase * twoPi)

        canvas.save()
        if (shake > 0f) canvas.translate(sin(shake * 6f * PI.toFloat()) * shake * 9f * density, 0f)
        if (successProgress > 0f) {
            val pop = 1f + 0.06f * sin(successProgress * PI.toFloat())
            canvas.scale(pop, pop, cx, cy)
        }

        // Glow: stacked wide strokes with falling alpha.
        val glow = if (mode == Mode.SCANNING) 0.34f else 0.16f + 0.10f * breathe
        ringPaint.color = color
        for (i in 4 downTo 1) {
            ringPaint.alpha = (255f * glow / i).toInt().coerceIn(0, 255)
            ringPaint.strokeWidth = (2f + i * 5f) * density
            canvas.drawCircle(cx, cy, r, ringPaint)
        }
        ringPaint.alpha = 255
        ringPaint.strokeWidth = 2.5f * density
        canvas.drawCircle(cx, cy, r, ringPaint)

        // Stylised fingerprint ridges.
        ridgePaint.color = color
        ridgePaint.strokeWidth = 2.2f * density
        val ridgeAlpha = (if (mode == Mode.SCANNING) 235f else 170f + 50f * breathe) * (1f - 0.8f * successProgress)
        ridgePaint.alpha = ridgeAlpha.toInt().coerceIn(0, 255)
        for (k in 0 until RIDGES) {
            val rr = r * (0.16f + k * 0.115f)
            rect.set(cx - rr, cy - rr, cx + rr, cy + rr)
            val s1 = 200f + k * 6f
            val w1 = 120f + k * 4f
            val s2 = s1 + w1 + 45f
            val w2 = 95f - k * 3f
            canvas.drawArc(rect, s1, w1, false, ridgePaint)
            canvas.drawArc(rect, s2, w2, false, ridgePaint)
        }

        // Scan line, clipped to the circle.
        if (mode == Mode.SCANNING) {
            canvas.save()
            clipPath.reset()
            clipPath.addCircle(cx, cy, r * 0.98f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            val y = cy - r + scanPos * 2f * r
            scanPaint.color = color
            scanPaint.alpha = 40
            scanPaint.strokeWidth = 26f * density
            canvas.drawLine(cx - r, y - 12f * density, cx + r, y - 12f * density, scanPaint)
            scanPaint.alpha = 220
            scanPaint.strokeWidth = 3f * density
            canvas.drawLine(cx - r, y, cx + r, y, scanPaint)
            canvas.restore()
        }

        // Success check mark, drawn progressively.
        if (successProgress > 0f) {
            checkPath.reset()
            checkPath.moveTo(cx - r * 0.28f, cy + r * 0.02f)
            checkPath.lineTo(cx - r * 0.07f, cy + r * 0.24f)
            checkPath.lineTo(cx + r * 0.32f, cy - r * 0.22f)
            val measure = PathMeasure(checkPath, false)
            checkSegment.reset()
            measure.getSegment(0f, measure.length * successProgress, checkSegment, true)
            checkPaint.strokeWidth = 6f * density
            canvas.drawPath(checkSegment, checkPaint)
        }
        canvas.restore()
    }

    private companion object {
        const val RIDGES = 6
    }
}

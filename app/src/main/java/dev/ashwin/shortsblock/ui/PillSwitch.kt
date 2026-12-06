package dev.ashwin.shortsblock.ui

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import dev.ashwin.shortsblock.R

/**
 * A flat, animated toggle drawn on a Canvas. Visual only: the parent [SettingRow] owns the
 * touch target, haptics and accessibility, so the whole row is one 64dp tap area.
 */
class PillSwitch @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var isChecked = false
        private set

    private var progress = 0f
    private var animator: ValueAnimator? = null
    private val evaluator = ArgbEvaluator()

    private val trackOff = context.getColor(R.color.switch_track_off)
    private val trackOn = context.getColor(R.color.accent)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.switch_thumb) }
    private val bounds = RectF()

    private val widthPx = context.dpi(50)
    private val heightPx = context.dpi(30)
    private val inset = context.dp(3f)

    fun setChecked(checked: Boolean, animate: Boolean) {
        val unchanged = checked == isChecked
        isChecked = checked
        val target = if (checked) 1f else 0f
        animator?.cancel()
        if (!animate || unchanged || !isLaidOut) {
            progress = target
            invalidate()
            return
        }
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = 220
            interpolator = EASE
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(resolveSize(widthPx, widthMeasureSpec), resolveSize(heightPx, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val h = height.toFloat()
        val r = h / 2f
        bounds.set(0f, 0f, width.toFloat(), h)
        trackPaint.color = evaluator.evaluate(progress, trackOff, trackOn) as Int
        canvas.drawRoundRect(bounds, r, r, trackPaint)

        val thumbR = r - inset
        val start = inset + thumbR
        val end = width - inset - thumbR
        // Thumb stretches slightly mid-travel, which reads as physical rather than mechanical.
        val stretch = context.dp(4f) * (1f - kotlin.math.abs(progress - 0.5f) * 2f)
        val cx = start + (end - start) * progress
        bounds.set(cx - thumbR - stretch / 2f, r - thumbR, cx + thumbR + stretch / 2f, r + thumbR)
        canvas.drawRoundRect(bounds, thumbR, thumbR, thumbPaint)
    }
}

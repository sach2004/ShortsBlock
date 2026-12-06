package dev.ashwin.shortsblock.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.animation.LinearInterpolator
import android.widget.Button
import dev.ashwin.shortsblock.R

/**
 * Press-and-hold to confirm. The fill sweeps left to right; release early and it rewinds.
 * Deliberate friction for the one action that weakens the app's purpose (pausing).
 * TalkBack and keyboard users activate it with a normal click.
 */
class HoldButton @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var label: String = ""
        set(value) {
            field = value
            contentDescription = value
            invalidate()
        }

    var onConfirm: (() -> Unit)? = null

    private var progress = 0f
    private var animator: ValueAnimator? = null
    private var confirmed = false

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.surface_alt) }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.accent) }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.ink)
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 15f, resources.displayMetrics)
    }
    private val textOnFillPaint = Paint(textPaint).apply { color = context.getColor(R.color.on_accent) }

    private val radius = context.dp(14f)
    private val heightPx = context.dpi(52)
    private val clip = Path()
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(
            getDefaultSize(suggestedMinimumWidth, widthMeasureSpec),
            resolveSize(heightPx, heightMeasureSpec),
        )
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        clip.reset()
        rect.set(0f, 0f, w.toFloat(), h.toFloat())
        clip.addRoundRect(rect, radius, radius, Path.Direction.CW)
    }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isEnabled) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                haptic(Haptic.TICK)
                startHold()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (!confirmed) rewind()
            }
        }
        return true
    }

    /** Reached only via accessibility or keyboard: confirm immediately. */
    override fun performClick(): Boolean {
        super.performClick()
        confirm()
        return true
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    private fun startHold() {
        confirmed = false
        animator?.cancel()
        val remaining = ((1f - progress) * HOLD_MS).toLong().coerceAtLeast(1L)
        animator = ValueAnimator.ofFloat(progress, 1f).apply {
            duration = remaining
            interpolator = LinearInterpolator()
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
                if (progress >= 1f && !confirmed) confirm()
            }
            start()
        }
    }

    private fun confirm() {
        if (confirmed) return
        confirmed = true
        animator?.cancel()
        progress = 1f
        invalidate()
        haptic(Haptic.CONFIRM)
        onConfirm?.invoke()
        postDelayed({ rewind() }, 350)
    }

    private fun rewind() {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, 0f).apply {
            duration = 260
            interpolator = EASE
            addUpdateListener {
                progress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val baseline = h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
        val fillW = w * progress

        canvas.save()
        canvas.clipPath(clip)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        if (fillW > 0f) canvas.drawRect(0f, 0f, fillW, h, fillPaint)
        canvas.drawText(label, w / 2f, baseline, textPaint)
        if (fillW > 0f) {
            canvas.clipRect(0f, 0f, fillW, h)
            canvas.drawText(label, w / 2f, baseline, textOnFillPaint)
        }
        canvas.restore()
    }

    override fun onDetachedFromWindow() {
        animator?.cancel()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val HOLD_MS = 900f
    }
}

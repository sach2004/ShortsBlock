package dev.ashwin.shortsblock.ui

import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import dev.ashwin.shortsblock.R

/** Title + subtitle + [PillSwitch]. The entire row is the tap target and reports itself as a Switch to TalkBack. */
class SettingRow @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : LinearLayout(context, attrs) {

    private val title: TextView
    private val subtitle: TextView
    private val toggle: PillSwitch

    var onChange: ((Boolean) -> Unit)? = null

    val isChecked: Boolean get() = toggle.isChecked

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        LayoutInflater.from(context).inflate(R.layout.view_setting_row, this, true)
        title = findViewById(R.id.row_title)
        subtitle = findViewById(R.id.row_subtitle)
        toggle = findViewById(R.id.row_switch)

        minimumHeight = context.dpi(64)
        setPadding(context.dpi(18), context.dpi(14), context.dpi(18), context.dpi(14))
        setBackgroundResource(R.drawable.bg_row)
        isClickable = true
        isFocusable = true

        context.obtainStyledAttributes(attrs, R.styleable.SettingRow).apply {
            title.text = getString(R.styleable.SettingRow_rowTitle)
            subtitle.text = getString(R.styleable.SettingRow_rowSubtitle)
            recycle()
        }

        setOnClickListener {
            val next = !toggle.isChecked
            toggle.setChecked(next, animate = true)
            haptic(if (next) Haptic.ON else Haptic.OFF)
            onChange?.invoke(next)
        }
    }

    fun setChecked(checked: Boolean) = toggle.setChecked(checked, animate = isLaidOut)

    override fun setEnabled(enabled: Boolean) {
        super.setEnabled(enabled)
        animate().alpha(if (enabled) 1f else 0.38f).setDuration(180).setInterpolator(EASE).start()
    }

    override fun getAccessibilityClassName(): CharSequence = Switch::class.java.name

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isCheckable = true
        info.isChecked = toggle.isChecked
    }
}

package com.widgets.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.widget.ImageViewCompat

/**
 * Aurora Obsidian design system — Material 3 Expressive shapes, tonal glass
 * surfaces, aurora gradients, bundled display typography and spring motion.
 */
object UiKit {

    const val BG = "#080A12"
    const val SURFACE = "#121629"
    const val SURFACE_HIGH = "#1B213A"
    const val STROKE = "#2B3352"
    const val TEXT = "#F7F8FF"
    const val TEXT_SUB = "#A3ACC8"
    const val TEXT_MUTED = "#737D9B"
    const val VIOLET = "#A78BFA"
    const val INDIGO = "#6366F1"
    const val CYAN = "#22D3EE"
    const val MINT = "#34D399"
    const val AMBER = "#FBBF24"
    const val ROSE = "#FB7185"

    enum class Font { DISPLAY, BODY, LABEL }

    private var displayFont: Typeface? = null
    private var bodyFont: Typeface? = null
    private var labelFont: Typeface? = null

    fun dp(context: Context, value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, context.resources.displayMetrics).toInt()

    fun dp(context: Context, value: Int): Int = dp(context, value.toFloat())

    fun color(hex: String): Int = Color.parseColor(hex)

    fun font(context: Context, kind: Font = Font.BODY): Typeface {
        return when (kind) {
            Font.DISPLAY -> displayFont ?: load(context, "fonts/PlusJakartaSans-Bold.ttf", Typeface.DEFAULT_BOLD)
                .also { displayFont = it }
            Font.LABEL -> labelFont ?: load(context, "fonts/SpaceGrotesk-Bold.ttf", Typeface.DEFAULT_BOLD)
                .also { labelFont = it }
            Font.BODY -> bodyFont ?: load(context, "fonts/Inter-SemiBold.ttf", Typeface.DEFAULT)
                .also { bodyFont = it }
        }
    }

    private fun load(context: Context, path: String, fallback: Typeface): Typeface =
        try {
            Typeface.createFromAsset(context.assets, path)
        } catch (_: Exception) {
            fallback
        }

    fun gradient(
        context: Context,
        orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.TL_BR,
        colors: IntArray,
        radiusDp: Float = 20f,
        strokeDp: Float = 0f,
        strokeColor: Int = Color.TRANSPARENT
    ): GradientDrawable = GradientDrawable(orientation, colors).apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = dp(context, radiusDp).toFloat()
        if (strokeDp > 0f) setStroke(dp(context, strokeDp), strokeColor)
    }

    fun solid(
        context: Context,
        fill: Int,
        radiusDp: Float = 20f,
        strokeDp: Float = 0f,
        strokeColor: Int = Color.TRANSPARENT
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dp(context, radiusDp).toFloat()
        if (strokeDp > 0f) setStroke(dp(context, strokeDp), strokeColor)
    }

    fun glass(
        context: Context,
        radiusDp: Float = 24f,
        fillHex: String = "#CF141A30",
        strokeHex: String = "#3B456B"
    ): GradientDrawable = gradient(
        context,
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(color("#E01B2340"), color(fillHex), color("#E60E1222")),
        radiusDp,
        1f,
        color(strokeHex)
    )

    fun pressable(
        context: Context,
        content: Drawable?,
        radiusDp: Float = 20f,
        rippleHex: String = "#40A78BFA"
    ): RippleDrawable {
        val mask = solid(context, Color.WHITE, radiusDp)
        return RippleDrawable(ColorStateList.valueOf(color(rippleHex)), content, mask)
    }

    /** Expressive spring press — returns false so the View's click listener still fires. */
    fun bindPress(view: View, scale: Float = 0.965f) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.animate().scaleX(scale).scaleY(scale)
                        .setDuration(110).setInterpolator(DecelerateInterpolator()).start()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.animate().scaleX(1f).scaleY(1f)
                        .setDuration(280).setInterpolator(OvershootInterpolator(1.15f)).start()
                }
            }
            false
        }
    }

    fun fadeIn(view: View, delay: Long = 0L, duration: Long = 380L, offsetDp: Float = 14f) {
        view.alpha = 0f
        view.translationY = dp(view.context, offsetDp).toFloat()
        view.animate()
            .alpha(1f).translationY(0f)
            .setStartDelay(delay)
            .setDuration(duration)
            .setInterpolator(DecelerateInterpolator(1.6f))
            .start()
    }

    fun staggerIn(views: Collection<View>, step: Long = 55L) {
        views.forEachIndexed { index, view -> fadeIn(view, index * step) }
    }

    fun text(
        context: Context,
        value: String,
        sizeSp: Float,
        textColor: Int = color(TEXT),
        font: Font = Font.BODY,
        gravity: Int = Gravity.START
    ): TextView = TextView(context).apply {
        text = value
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(textColor)
        typeface = UiKit.font(context, font)
        this.gravity = gravity
        includeFontPadding = false
    }

    fun icon(
        context: Context,
        @DrawableRes res: Int,
        sizeDp: Float,
        tint: Int = color(TEXT)
    ): ImageView = ImageView(context).apply {
        setImageResource(res)
        scaleType = ImageView.ScaleType.FIT_CENTER
        ImageViewCompat.setImageTintList(this, ColorStateList.valueOf(tint))
        layoutParams = ViewGroup.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
    }

    fun iconButton(
        context: Context,
        @DrawableRes res: Int,
        sizeDp: Float = 40f,
        tint: Int = color(TEXT),
        background: Drawable? = null,
        onClick: (() -> Unit)? = null
    ): FrameLayout = FrameLayout(context).apply {
        val box = dp(context, sizeDp)
        layoutParams = FrameLayout.LayoutParams(box, box)
        this.background = pressable(context, background ?: solid(context, color("#D41B2138"), sizeDp / 2f, 1f, color("#3A4368")), sizeDp / 2f)
        addView(icon(context, res, sizeDp * 0.52f, tint).apply {
            layoutParams = FrameLayout.LayoutParams(box, box, Gravity.CENTER)
        })
        onClick?.let { click -> setOnClickListener { click() } }
        bindPress(this)
    }

    fun pillButton(
        context: Context,
        label: String,
        @DrawableRes iconRes: Int = 0,
        background: Drawable,
        textColor: Int = color(TEXT),
        sizeSp: Float = 13f,
        heightDp: Float = 44f,
        radiusDp: Float = 20f,
        onClick: (() -> Unit)? = null
    ): TextView = TextView(context).apply {
        text = label
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(textColor)
        typeface = UiKit.font(context, Font.LABEL)
        gravity = Gravity.CENTER
        includeFontPadding = false
        if (iconRes != 0) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(iconRes, 0, 0, 0)
            compoundDrawablePadding = dp(context, 8)
            compoundDrawableTintList = ColorStateList.valueOf(textColor)
        }
        this.background = pressable(context, background, radiusDp)
        minimumHeight = dp(context, heightDp)
        setPadding(dp(context, 16), 0, dp(context, 16), 0)
        onClick?.let { click -> setOnClickListener { click() } }
        bindPress(this)
    }

    fun chipStates(
        context: Context,
        checkedFill: Int = color("#5342B8"),
        uncheckedFill: Int = color("#CC1B2138"),
        checkedStroke: Int = color("#99A78BFA"),
        uncheckedStroke: Int = color("#3B4569"),
        radiusDp: Float = 999f
    ): StateListDrawable = StateListDrawable().apply {
        addState(
            intArrayOf(android.R.attr.state_checked),
            solid(context, checkedFill, radiusDp, 1f, checkedStroke)
        )
        addState(
            intArrayOf(),
            solid(context, uncheckedFill, radiusDp, 1f, uncheckedStroke)
        )
    }

    fun checkedTextColor(checked: Int = color(TEXT), unchecked: Int = color(TEXT_SUB)): ColorStateList =
        ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
            intArrayOf(checked, unchecked)
        )

    fun blend(baseHex: String, overlayHex: String, ratio: Float): Int =
        ColorUtils.blendARGB(color(baseHex), color(overlayHex), ratio)

    fun drawable(context: Context, @DrawableRes res: Int): Drawable? =
        ContextCompat.getDrawable(context, res)
}

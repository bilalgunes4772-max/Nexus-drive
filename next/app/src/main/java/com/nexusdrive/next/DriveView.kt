// SPDX-License-Identifier: AGPL-3.0-only
package com.nexusdrive.next

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

/** A single decision on the way in. No extra chrome or player over the projected dashboard. */
class DriveView(context: Context, val act: (Action) -> Unit, settings: () -> Unit) : FrameLayout(context) {
    private val density = resources.displayMetrics.density
    private fun dp(n: Int) = (n * density).roundToInt()
    private val sw = resources.configuration.screenWidthDp
    private val sh = resources.configuration.screenHeightDp
    private val wide = sw > sh && sw >= 540
    private val compact = sh < 390 || sw < 350
    private val sky = Horizon(context, wide)
    private val heading = caption(if (compact) 26f else if (sw >= 900) 40f else 32f, "#F6F9FF")
    private val hint = caption(if (compact) 16f else 18f, "#B8C7DC")
    private val action = Button(context)
    private fun caption(size: Float, tint: String) = TextView(context).apply {
        setTextColor(Color.parseColor(tint))
        setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
        gravity = if (wide) Gravity.START else Gravity.CENTER
        includeFontPadding = false
        setLineSpacing(0f, 1.1f)
    }
    private fun rounded(tint: String, radius: Int): RippleDrawable {
        val fill = GradientDrawable().apply { setColor(Color.parseColor(tint)); cornerRadius = dp(radius).toFloat() }
        return RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), fill, null)
    }

    init {
        setBackgroundColor(0xff090F18.toInt())
        addView(sky, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL or if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL
            val pad = if (wide) dp((sw * .067f).toInt()) else dp(22)
            setPadding(pad, dp(12), if (wide) dp(4) else pad, dp(12))
        }
        heading.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        heading.letterSpacing = -.025f
        heading.accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_POLITE
        content.addView(heading, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        content.addView(hint, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(11) })
        action.apply {
            isAllCaps = false
            textSize = 17f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            minHeight = dp(if (compact) 50 else 57)
            setPadding(dp(25), dp(10), dp(25), dp(10))
            minWidth = dp(170)
            elevation = 0f
            letterSpacing = 0f
        }
        content.addView(action, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply {
            topMargin = dp(if (compact) 20 else 30)
        })
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            addView(content, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(if (wide) dp((sw * .56f).toInt()) else MATCH_PARENT, MATCH_PARENT,
            if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL).apply {
            topMargin = if (wide) dp(if (compact) 32 else 40) else dp((sh * .35f).toInt())
            bottomMargin = if (wide) dp(10) else dp(20)
        })
        val button = ImageButton(context).apply {
            contentDescription = "Ayarlar"
            setImageResource(R.drawable.nd_settings)
            background = rounded("#422D4058", 25)
            setOnClickListener { settings() }
        }
        addView(button, LayoutParams(dp(50), dp(50), Gravity.TOP or Gravity.END).apply {
            topMargin = dp(12); marginEnd = dp(16)
        })
        ViewCompat.setOnApplyWindowInsetsListener(this) { v, insets ->
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(cut.left, cut.top, cut.right, cut.bottom)
            insets
        }
    }

    private var previous: Panel? = null

    fun show(panel: Panel) {
        if (previous == panel) return
        previous = panel
        heading.text = panel.title
        hint.text = panel.hint
        sky.phase = panel.progress
        val intent = panel.action
        action.visibility = if (intent == null) View.GONE else View.VISIBLE
        action.text = intent?.label
        val subdued = intent == Action.STOP
        action.background = rounded(if (subdued) "#213247" else "#8DE7FF", 32)
        action.setTextColor(Color.parseColor(if (subdued) "#D4E7FF" else "#052334"))
        action.setOnClickListener { if (intent != null) act(intent) }
    }
}

/** Drawn at the actual display resolution. Static when idle, even on low memory units. */
private class Horizon(context: Context, val wide: Boolean) : View(context) {
    var phase = 0
        set(value) { field = value; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Path()
    override fun onDraw(c: Canvas) {
        val x = width * if (wide) .755f else .5f
        val y = height * if (wide) .51f else .245f
        val r = minOf(width * if (wide) .165f else .29f, height * if (wide) .31f else .155f)
        if (r < 1f) return
        c.save()
        c.translate(x, y)
        c.scale(r / 100f, r / 100f)
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(0f, 0f, 224f, intArrayOf(0xff194B73.toInt(), 0xff102840.toInt(), 0x00090f18),
            floatArrayOf(0f,.44f,1f), Shader.TileMode.CLAMP)
        c.drawCircle(0f, 0f, 225f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .8f
        for (i in 0..7) {
            val t = i * 8f
            paint.color = Color.argb(63-i*7, 88, 159, 227)
            line.reset()
            line.moveTo(-208f, 78f+t)
            line.cubicTo(-120f, 82f+t, -92f, -45f+t, 0f, 19f+t)
            line.cubicTo(82f, 66f+t, 100f, -74f+t, 225f, -26f+t)
            c.drawPath(line, paint)
        }
        paint.color = 0x515491BD
        c.drawCircle(0f, 0f, 99f, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xff0D1D30.toInt()
        c.drawCircle(0f, 0f, 77f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 3f
        for (i in 0 until 5) {
            paint.color = if (i < phase) 0xff85E7FF.toInt() else 0x65437CA5
            c.drawArc(-78f,-78f,78f,78f,-88f+i*72f,67f,false,paint)
        }
        c.rotate(20f)
        paint.style = Paint.Style.FILL
        line.reset()
        line.moveTo(0f,-47f); line.lineTo(38f,39f); line.lineTo(0f,21f); line.close()
        paint.color = 0xff4589FF.toInt()
        c.drawPath(line,paint)
        line.reset()
        line.moveTo(0f,-47f); line.lineTo(-38f,39f); line.lineTo(0f,21f); line.close()
        paint.color = 0xff9CEBFF.toInt()
        c.drawPath(line, paint)
        c.restore()
    }
}

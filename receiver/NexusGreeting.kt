package com.andrerinas.openheadunit.view

import android.content.Context
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextClock
import android.widget.TextView
import com.andrerinas.openheadunit.R

/** Local greeting, real system clock, no network or synthetic vehicle data. */
internal class NexusGreeting(context: Context) : LinearLayout(context) {
    private val day = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO
    private fun dp(v: Int) = (v * resources.displayMetrics.density + .5f).toInt()
    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(14),dp(3),dp(16),dp(3))
        background = Horizon(day)
        val words = LinearLayout(context).apply { orientation = VERTICAL; gravity = Gravity.CENTER_VERTICAL }
        val title = TextView(context).apply {
            setText(R.string.nexus_greeting)
            textSize = 19f
            setTextColor(if(day) 0xff18212b.toInt() else Color.WHITE)
            typeface = Typeface.create("sans-serif-medium",Typeface.NORMAL)
            includeFontPadding = false
            maxLines = 1
        }
        val subtitle = TextView(context).apply {
            setText(R.string.nexus_good_drive)
            textSize = 12f
            setTextColor(if(day) 0xff526170.toInt() else 0xffb3becb.toInt())
            includeFontPadding = false
            maxLines = 1
        }
        words.addView(title); words.addView(subtitle)
        addView(words, LayoutParams(0,-1,1f))
        addView(TextClock(context).apply {
            format12Hour = "HH:mm"; format24Hour = "HH:mm"
            textSize = 20f
            setTextColor(if(day) 0xff18212b.toInt() else Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            typeface = Typeface.create("sans-serif-medium",Typeface.NORMAL)
        }, LayoutParams(-2,-1))
        isClickable = true
    }
    private class Horizon(private val day:Boolean) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ridge = Path()
        override fun draw(canvas: Canvas) {
            val w = bounds.width().toFloat(); val h = bounds.height().toFloat()
            if(w<=0 || h<=0) return
            canvas.save(); canvas.translate(bounds.left.toFloat(),bounds.top.toFloat())
            paint.shader = LinearGradient(0f,0f,w,0f,if(day) intArrayOf(0xffe7ebef.toInt(),0xffd3dbe5.toInt(),0xffe7ebef.toInt()) else intArrayOf(0xff090d13.toInt(),0xff43232e.toInt(),0xff090d13.toInt()),null,Shader.TileMode.CLAMP)
            canvas.drawRect(0f,0f,w,h,paint)
            paint.shader = null
            paint.color = if(day) 0xffbdc8d4.toInt() else 0xff151c28.toInt()
            ridge.reset(); ridge.moveTo(w*.25f,h); ridge.lineTo(w*.43f,h*.65f); ridge.lineTo(w*.54f,h*.26f); ridge.lineTo(w*.60f,h*.56f); ridge.lineTo(w*.68f,h*.16f); ridge.lineTo(w*.79f,h*.77f); ridge.lineTo(w*.92f,h); ridge.close()
            canvas.drawPath(ridge,paint)
            canvas.restore()
        }
        override fun setAlpha(alpha:Int) { paint.alpha=alpha }
        override fun setColorFilter(filter:ColorFilter?) { paint.colorFilter=filter }
        @Suppress("DEPRECATION") override fun getOpacity():Int = PixelFormat.OPAQUE
    }
}

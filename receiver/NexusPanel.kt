package com.andrerinas.openheadunit.view

import android.content.Context
import android.graphics.BitmapFactory
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.drawable.RippleDrawable
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.LayerDrawable
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import com.andrerinas.openheadunit.R
import com.andrerinas.openheadunit.aap.NightOverlayState
import com.google.protobuf.ByteString
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.Future
import android.os.SystemClock

/** A native side card, not a screen capture. The real AA canvas stays a separate sibling. */
internal class NexusPanel(context: Context, private val sendKey: (Int) -> Unit, private val closePanel: () -> Unit) : LinearLayout(context) {
    private val main = Handler(Looper.getMainLooper())
    private val artworkWorker = Executors.newSingleThreadExecutor()
    private var artKey = ByteString.EMPTY
    private var artGeneration = 0
    private var artTask: Future<*>? = null
    private var latest = NightOverlayState.Content()
    private var anchorMs = 0L
    private var lastPosition = 0L
    private var lastPlaying: Boolean? = null
    private var lastDuration = 0L
    private val tick = object : Runnable {
        override fun run() {
            if (closed || !connected || !isShown) return
            renderProgress()
            if (latest.isPlaying == true) main.postDelayed(this, 1000)
        }
    }
    private var closed = false
    private var connected = false
    private val day = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_NO
    private val textPrimary = if(day) 0xff18212b.toInt() else 0xfff3f5f7.toInt()
    private val muted = if(day) 0xff526170.toInt() else 0xffaab5c2.toInt()
    private val neutralAccent = if(day) 0xff245c9b.toInt() else 0xffa6c8f5.toInt()
    private var accent = neutralAccent
    private val panelColor = if(day) 0xffe7ebef.toInt() else 0xff101419.toInt()
    private val cardColor = if(day) 0xfff9fafb.toInt() else 0xff1b222b.toInt()
    private val buttonColor = if(day) 0xffe5eaf0.toInt() else 0xff303b48.toInt()
    private val trackColor = if(day) 0xffd3dce5.toInt() else 0xff394450.toInt()
    private val source = label(13f, accent, true)
    private val title = label(22f, textPrimary, true).apply { maxLines = 2 }
    private val artist = label(14f, muted)
    private val art = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = shape(buttonColor, 14)
        clipToOutline = true
        contentDescription = context.getString(R.string.nexus_album_cover)
    }
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; minimumHeight = 0 }
    private val elapsed = label(12f, muted)
    private val totalTime = label(12f, muted).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL }
    private val times = LinearLayout(context).apply { orientation = HORIZONTAL }
    private val artFrame = android.widget.FrameLayout(context)
    private val compactArt = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = shape(buttonColor, 9)
        clipToOutline = true
        contentDescription = context.getString(R.string.nexus_album_cover)
        visibility = GONE
    }
    private val quick = LinearLayout(context)
    private val navButton = control(R.drawable.nexus_ic_nav, R.string.nexus_map, 65538)
    private val phoneButton = control(R.drawable.nexus_ic_phone, R.string.nexus_phone, 65540)
    private val voiceButton = control(R.drawable.nexus_ic_voice, R.string.nexus_voice, KeyEvent.KEYCODE_SEARCH)
    private val previous = control(R.drawable.nexus_ic_prev, R.string.nexus_previous, KeyEvent.KEYCODE_MEDIA_PREVIOUS)
    private val play = control(R.drawable.nexus_ic_play, R.string.nexus_play, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
    private val next = control(R.drawable.nexus_ic_next, R.string.nexus_next, KeyEvent.KEYCODE_MEDIA_NEXT)
    private val road = label(16f, textPrimary, true).apply { maxLines = 2 }
    private val maneuver = label(13f, muted).apply { maxLines = 2 }
    private val routeCard = column()
    private val routeHeading = label(11f, accent, true).apply { setText(R.string.nexus_next_turn) }
    private val mediaCard = column()
    private val controls = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
    private val expand = ImageButton(context).apply {
        setImageResource(R.drawable.nexus_ic_expand)
        setColorFilter(textPrimary)
        background = ripple(buttonColor, 12)
        setPadding(dp(12), dp(12), dp(12), dp(12))
        contentDescription = context.getString(R.string.nexus_full_map)
        setOnClickListener { closePanel() }
    }

    init {
        orientation = VERTICAL
        setPadding(dp(10), dp(10), dp(10), dp(10))
        setBackgroundColor(panelColor)
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(source, LayoutParams(0, dp(48), 1f))
         top.addView(expand, LayoutParams(dp(48), dp(48)))
        addView(top, LayoutParams(-1, -2))
        mediaCard.background = shape(cardColor, 20)
        mediaCard.setPadding(dp(12), dp(10), dp(12), dp(10))
        art.scaleType = ImageView.ScaleType.FIT_CENTER
        artFrame.addView(art, android.widget.FrameLayout.LayoutParams(-1,-1))
        mediaCard.addView(artFrame, LayoutParams(-1, 0, 1f))
        val trackRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        trackRow.addView(compactArt, LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(8) })
        val trackText = column()
        trackText.addView(title, LayoutParams(-1, -2))
        trackText.addView(artist, LayoutParams(-1, dp(22)))
        trackRow.addView(trackText, LayoutParams(0, -2, 1f))
        mediaCard.addView(trackRow, LayoutParams(-1, -2).apply { topMargin = dp(6) })
        mediaCard.addView(progress, LayoutParams(-1, dp(5)).apply { topMargin = dp(8) })
        times.addView(elapsed, LayoutParams(0, dp(19), 1f))
        times.addView(totalTime, LayoutParams(0, dp(19), 1f))
        mediaCard.addView(times, LayoutParams(-1, -2))
        listOf(previous, play, next).forEachIndexed { index, view ->
            controls.addView(view, LayoutParams(0, dp(48), if(index == 1) 1.3f else 1f).apply { if(index > 0) leftMargin = dp(6) })
        }
        mediaCard.addView(controls, LayoutParams(-1, -2).apply { topMargin = dp(4) })
        addView(mediaCard, LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        routeCard.background = shape(cardColor, 16)
        routeCard.setPadding(dp(10), dp(8), dp(10), dp(8))
        routeCard.addView(routeHeading)
        routeCard.addView(road); routeCard.addView(maneuver)
        addView(routeCard, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        routeCard.visibility = GONE
        listOf(navButton, phoneButton, voiceButton).forEachIndexed { index, view ->
            quick.addView(view, LayoutParams(0, dp(48), 1f).apply { if(index > 0) leftMargin = dp(6) })
        }
        addView(quick, LayoutParams(-1, -2).apply { topMargin = dp(8) })
        isClickable = true
        applyAccent(neutralAccent)
        connection(false)
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Keep touch targets and song text visible before allocating any height to the cover.
        updateDensityLayout()
    }
    private fun updateDensityLayout() {
        val compact = height < dp(465) || width < dp(230)
        val tight = height < dp(360)
        val hasArt = !latest.artwork.isEmpty
        artFrame.visibility = if (!compact && hasArt) VISIBLE else GONE
        compactArt.visibility = if(compact && hasArt) VISIBLE else GONE
        title.textSize = if (compact) 18f else 22f
        title.maxLines = if (compact) 1 else 2
        routeHeading.visibility = if (compact) GONE else VISIBLE
        road.maxLines = if (compact) 1 else 2
        maneuver.maxLines = if (compact) 1 else 2
        routeCard.visibility = if(latest.navigation != null && height >= dp(440)) VISIBLE else GONE
        if (tight) {
            mediaCard.setPadding(dp(8), dp(6), dp(8), dp(6))
            setPadding(dp(6), dp(6), dp(6), dp(6))
        } else {
            mediaCard.setPadding(dp(12), dp(10), dp(12), dp(10))
            setPadding(dp(10), dp(10), dp(10), dp(10))
        }
    }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        // This override can run during View construction: only schedule after attach.
        if (windowToken == null) return
        main.removeCallbacks(tick)
        if (visibility == VISIBLE && connected && !closed) main.post(tick)
    }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        main.removeCallbacks(tick)
        if (connected && !closed) main.post(tick)
    }
    override fun onDetachedFromWindow() {
        main.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density + .5f).toInt()
    private fun shape(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat() }
    private fun ripple(color: Int, radius: Int): RippleDrawable =
        RippleDrawable(ColorStateList.valueOf(if(day) 0x22000000 else 0x26ffffff), shape(color,radius), shape(Color.WHITE,radius))
    private fun applyAccent(color: Int) {
        accent = color
        source.setTextColor(color)
        routeHeading.setTextColor(color)
        play.background = ripple(color, 18)
        play.setColorFilter(if(day) Color.WHITE else 0xff101922.toInt())
        val base = shape(trackColor, 3)
        val fill = ClipDrawable(shape(color, 3), Gravity.START, ClipDrawable.HORIZONTAL)
        val layers = LayerDrawable(arrayOf(base,fill))
        layers.setId(0,android.R.id.background)
        layers.setId(1,android.R.id.progress)
        progress.progressDrawable = layers
        renderProgress()
    }
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun label(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        textSize = size; setTextColor(color); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL; includeFontPadding = true
        if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
    }
    private fun control(icon: Int, description: Int, key: Int) = ImageButton(context).apply {
        setImageResource(icon); setColorFilter(textPrimary); scaleType = ImageView.ScaleType.CENTER_INSIDE; setPadding(dp(11), dp(11), dp(11), dp(11))
        background = ripple(buttonColor, 14)
        contentDescription = context.getString(description)
        setOnClickListener { if (connected) sendKey(key) }
    }
    fun connection(ready: Boolean) {
        if (connected == ready && ready) return
        connected = ready
        for (button in listOf(previous, play, next, navButton, phoneButton, voiceButton)) { button.isEnabled = ready; button.alpha = if(ready) 1f else .45f }
        main.removeCallbacks(tick)
        if (!ready) render(NightOverlayState.Content())
        else if (isShown) main.post(tick)
    }
    fun render(incoming: NightOverlayState.Content) {
        if (closed) return
        val content = if (connected) incoming else NightOverlayState.Content()
        val trackChanged = latest.title != content.title || latest.artist != content.artist || latest.source != content.source
        if(trackChanged || content.positionSeconds != lastPosition || content.isPlaying != lastPlaying || content.durationSeconds != lastDuration) {
            anchorMs = SystemClock.elapsedRealtime()
            lastPosition = content.positionSeconds
            lastPlaying = content.isPlaying
            lastDuration = content.durationSeconds
        }
        latest = content
        main.removeCallbacks(tick)
        if(connected && isShown && content.isPlaying == true) main.postDelayed(tick, 1000)
        val media = content.source.lowercase(Locale.ROOT)
        source.text = when {
            media.contains("spotify") -> "Spotify"
            media.contains("youtube") -> "YouTube Music"
            content.source.isNotBlank() -> content.source.take(80)
            else -> context.getString(R.string.nexus_media)
        }
        title.text = content.title.ifBlank { context.getString(R.string.nexus_no_track) }
        artist.text = content.artist
        play.setImageResource(if(content.isPlaying == true) R.drawable.nexus_ic_pause else R.drawable.nexus_ic_play)
        play.contentDescription = context.getString(if(content.isPlaying == true) R.string.nexus_pause else R.string.nexus_play)
        renderProgress()
        updateDensityLayout()
        if(artKey != content.artwork) {
            artTask?.cancel(true)
            artKey = content.artwork; val generation = ++artGeneration
            art.setImageDrawable(null)
            compactArt.setImageDrawable(null)
            applyAccent(neutralAccent)
            if (!artKey.isEmpty && artKey.size() <= 1024 * 1024) {
                val bytes = artKey.toByteArray()
                artTask = artworkWorker.submit {
                    val bitmap = try {
                        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                        if(options.outWidth <= 0 || options.outHeight <= 0 || options.outWidth > 12000 || options.outHeight > 12000) null
                        else {
                            var sample = 1
                            while(maxOf(options.outWidth,options.outHeight) / sample > 512) sample *= 2
                            BitmapFactory.decodeByteArray(bytes,0,bytes.size,BitmapFactory.Options().apply { inSampleSize = sample })
                        }
                    } catch(_: Exception) { null }
                    // Pick a restrained hue from a small sample, off the UI thread.
                    val tint = if(bitmap == null) neutralAccent else runCatching {
                        var r = 0; var g = 0; var b = 0; var count = 0
                        for(y in 1..5) for(x in 1..5) {
                            val pixel = bitmap.getPixel((bitmap.width-1)*x/6,(bitmap.height-1)*y/6)
                            if(Color.alpha(pixel) >= 200) {
                                r += Color.red(pixel); g += Color.green(pixel); b += Color.blue(pixel); count++
                            }
                        }
                        if(count == 0) neutralAccent else {
                            val hsv = FloatArray(3)
                            Color.colorToHSV(Color.rgb(r/count,g/count,b/count),hsv)
                            if(hsv[1] < .16f) neutralAccent else Color.HSVToColor(floatArrayOf(hsv[0],if(day) .65f else .30f,if(day) .42f else .95f))
                        }
                    }.getOrDefault(neutralAccent)
                    main.post {
                        if(!closed && generation == artGeneration) {
                            art.setImageBitmap(bitmap); compactArt.setImageBitmap(bitmap); applyAccent(tint)
                        } else bitmap?.recycle()
                    }
                }
            }
        }
        val nav = content.navigation
        routeCard.visibility = if(nav == null || height < dp(440)) GONE else VISIBLE
        if(nav != null) {
            road.text = nav.road?.takeIf { it.isNotBlank() } ?: nav.maneuver
            val distance = nav.distanceMeters?.takeIf { it >= 0 }?.let { if(it < 1000) "$it m" else String.format(Locale.getDefault(),"%.1f km",it/1000.0) }
            maneuver.text = listOfNotNull(distance, nav.maneuver.takeIf { it.isNotBlank() }).joinToString(" · ")
        }
    }
    private fun renderProgress() {
        val duration = latest.durationSeconds
        val position = NexusPlaybackClock.position(latest.positionSeconds, duration, latest.isPlaying == true && connected, anchorMs, SystemClock.elapsedRealtime())
        progress.visibility = if(duration > 0) VISIBLE else GONE
        times.visibility = if(duration > 0) VISIBLE else GONE
        progress.progress = if(duration > 0) (1000.0 * position.coerceIn(0,duration) / duration).toInt() else 0
        elapsed.text = if(duration > 0) time(position.coerceIn(0,duration)) else ""
        totalTime.text = if(duration > 0) time(duration) else ""
    }
    private fun time(s: Long) = String.format(Locale.ROOT,"%d:%02d",s/60,s%60)
    fun close() { closed = true; ++artGeneration; artTask?.cancel(true); artworkWorker.shutdownNow(); main.removeCallbacksAndMessages(null); art.setImageDrawable(null); compactArt.setImageDrawable(null) }
}

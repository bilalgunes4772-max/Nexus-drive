package com.andrerinas.openheadunit.view

import android.content.Context
import android.graphics.BitmapFactory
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
    private val textPrimary = 0xfff1f5fb.toInt()
    private val muted = 0xffaebcd0.toInt()
    private val accent = 0xff9bbdff.toInt()
    private val source = label(13f, accent, true)
    private val title = label(20f, textPrimary, true).apply { maxLines = 2 }
    private val artist = label(14f, muted)
    private val art = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = shape(0xff253449.toInt(), 12)
        contentDescription = context.getString(R.string.nexus_album_cover)
    }
    private val progress = ProgressBar(context, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
    private val elapsed = label(12f, muted)
    private val artFrame = android.widget.FrameLayout(context)
    private val compactArt = ImageView(context).apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        background = shape(0xff253449.toInt(), 8)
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

    init {
        orientation = VERTICAL
        setPadding(dp(8), dp(8), dp(8), dp(8))
        setBackgroundColor(0xff0b0f15.toInt())
        val top = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(source, LayoutParams(0, dp(48), 1f))
        val expand = ImageButton(context).apply {
            setImageResource(R.drawable.nexus_ic_expand)
            setColorFilter(textPrimary)
            background = shape(0xff202a38.toInt(), 10)
            contentDescription = context.getString(R.string.nexus_full_map)
            setOnClickListener { closePanel() }
        }
        top.addView(expand, LayoutParams(dp(48), dp(48)))
        addView(top, LayoutParams(-1, -2))
        mediaCard.background = shape(0xff18212e.toInt(), 16)
        mediaCard.setPadding(dp(10), dp(8), dp(10), dp(8))
        artFrame.addView(art, android.widget.FrameLayout.LayoutParams(-1,-1))
        mediaCard.addView(artFrame, LayoutParams(-1, 0, 1f))
        val trackRow = LinearLayout(context).apply { gravity = Gravity.CENTER_VERTICAL }
        trackRow.addView(compactArt, LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(8) })
        val trackText = column()
        trackText.addView(title, LayoutParams(-1, -2))
        trackText.addView(artist, LayoutParams(-1, dp(22)))
        trackRow.addView(trackText, LayoutParams(0, -2, 1f))
        mediaCard.addView(trackRow, LayoutParams(-1, -2).apply { topMargin = dp(6) })
        mediaCard.addView(progress, LayoutParams(-1, dp(10)))
        mediaCard.addView(elapsed, LayoutParams(-1, dp(20)))
        val controls = LinearLayout(context)
        listOf(previous, play, next).forEachIndexed { index, view ->
            controls.addView(view, LayoutParams(0, dp(48), 1f).apply { if(index > 0) leftMargin = dp(4) })
        }
        mediaCard.addView(controls, LayoutParams(-1, -2))
        addView(mediaCard, LayoutParams(-1, 0, 1f).apply { topMargin = dp(8) })
        routeCard.background = shape(0xff151c27.toInt(), 14)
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
        connection(false)
    }
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        // Keep touch targets and song text visible before allocating any height to the cover.
        val compact = h < dp(440)
        artFrame.visibility = if (compact || latest.artwork.isEmpty) GONE else VISIBLE
        compactArt.visibility = if(compact && !latest.artwork.isEmpty) VISIBLE else GONE
        title.textSize = if (compact) 17f else 20f
        title.maxLines = if (compact) 1 else 2
        routeHeading.visibility = if (compact) GONE else VISIBLE
        road.maxLines = if (compact) 1 else 2
        maneuver.maxLines = if (compact) 1 else 2
        routeCard.visibility = if(latest.navigation != null && h >= dp(400)) VISIBLE else GONE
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
    private fun column() = LinearLayout(context).apply { orientation = VERTICAL }
    private fun label(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        textSize = size; setTextColor(color); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL; includeFontPadding = true
        if (bold) setTypeface(Typeface.DEFAULT, Typeface.BOLD)
    }
    private fun control(icon: Int, description: Int, key: Int) = ImageButton(context).apply {
        setImageResource(icon); setColorFilter(Color.WHITE); scaleType = ImageView.ScaleType.CENTER_INSIDE; setPadding(dp(11), dp(11), dp(11), dp(11))
        background = shape(if (key == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE) 0xff355685.toInt() else 0xff253449.toInt(), 10)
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
        artFrame.visibility = if(height >= dp(440) && !content.artwork.isEmpty) VISIBLE else GONE
        compactArt.visibility = if(height < dp(440) && !content.artwork.isEmpty) VISIBLE else GONE
        if(artKey != content.artwork) {
            artTask?.cancel(true)
            artKey = content.artwork; val generation = ++artGeneration
            art.setImageDrawable(null)
            compactArt.setImageDrawable(null)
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
                    main.post { if(!closed && generation == artGeneration) { art.setImageBitmap(bitmap); compactArt.setImageBitmap(bitmap) } else bitmap?.recycle() }
                }
            }
        }
        val nav = content.navigation
        routeCard.visibility = if(nav == null || (height > 0 && height < dp(400))) GONE else VISIBLE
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
        elapsed.visibility = if(duration > 0) VISIBLE else GONE
        progress.progress = if(duration > 0) (1000.0 * position.coerceIn(0,duration) / duration).toInt() else 0
        elapsed.text = if(duration > 0) "${time(position.coerceIn(0,duration))}  /  ${time(duration)}" else ""
    }
    private fun time(s: Long) = String.format(Locale.ROOT,"%d:%02d",s/60,s%60)
    fun close() { closed = true; ++artGeneration; artTask?.cancel(true); artworkWorker.shutdownNow(); main.removeCallbacksAndMessages(null); art.setImageDrawable(null); compactArt.setImageDrawable(null) }
}

#!/usr/bin/env python3
"""Nexus native side panel: actual AA session metadata; preserve the original projection surface."""
from pathlib import Path
import sys
root = Path(sys.argv[1])
res = root / "app/src/main/res"
code = root / "app/src/main/java/com/andrerinas/openheadunit"
def replace_once(s, old, new):
    assert s.count(old) == 1, old
    return s.replace(old,new)
def edit(p, transform):
    p.write_text(transform(p.read_text(encoding="utf-8")), encoding="utf-8")
# A separate sibling, so no map pixels or safety alerts get covered by the native card.
def layout(s):
    s = replace_once(s, '<FrameLayout xmlns:android="http://schemas.android.com/apk/res/android"\n    android:id="@+id/container"\n    android:layout_width="match_parent"','<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"\n    android:id="@+id/nexus_projection_root"\n    android:orientation="horizontal"\n    android:layout_width="match_parent"\n    android:layout_height="match_parent"\n    android:background="#0B0F15">\n<FrameLayout\n    android:id="@+id/container"\n    android:layout_weight="1"\n    android:layout_width="0dp"')
    assert s.rstrip().endswith("</FrameLayout>")
    return s.rstrip()+"\n</LinearLayout>\n"
edit(res/"layout/activity_headunit.xml", layout)
# Session owner checks are retained; stale and retired sessions still clear/reject updates.
def state(s):
    s=replace_once(s,'val isPlaying: Boolean? = null','val isPlaying: Boolean? = null,\n        val source: String = "",\n        val durationSeconds: Long = 0,\n        val positionSeconds: Long = 0,\n        val artwork: com.google.protobuf.ByteString = com.google.protobuf.ByteString.EMPTY')
    s=replace_once(s,'artist = metadata.artist.trim()','artist = metadata.artist.trim(),\n            durationSeconds = if(metadata.hasDurationSeconds()) metadata.durationSeconds.toLong() and 0xffffffffL else 0,\n            positionSeconds = if(mutableContent.value.title == metadata.song.trim() && mutableContent.value.artist == metadata.artist.trim()) mutableContent.value.positionSeconds else 0,\n            artwork = metadata.albumArt.takeIf { it.size() <= 1024 * 1024 } ?: com.google.protobuf.ByteString.EMPTY')
    s=replace_once(s,'if (owner !== session || !session.isActive || !status.hasState()) return\n        mutableContent.value = mutableContent.value.copy(\n            isPlaying = status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING\n        )','if (owner !== session || !session.isActive) return\n        val old = mutableContent.value\n        mutableContent.value = old.copy(\n            isPlaying = if(status.hasState()) status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING else old.isPlaying,\n            source = if(status.hasMediaSource()) status.mediaSource.trim() else old.source,\n            positionSeconds = if(status.hasPlaybackSeconds()) status.playbackSeconds.toLong() and 0xffffffffL else old.positionSeconds\n        )')
    return s
edit(code/"aap/NightOverlayState.kt",state)
# Native panel is disabled for small/portrait screens, PiP, HUD, dimming and locked views.
def activity(s):
    s=replace_once(s,'private var nightOverlay: NightProjectionOverlay? = null','''private var nightOverlay: NightProjectionOverlay? = null
    private var nexusPanel: com.andrerinas.openheadunit.view.NexusPanel? = null
    private var nexusPanelTouch = false
    private var nexusPanelRequested = false
    private val nexusPrefs by lazy { getSharedPreferences("nexus_cockpit", MODE_PRIVATE) }

    private fun updateNexusPanel() {
        val panel = nexusPanel ?: return
        val cfg = resources.configuration
        val wide = cfg.screenWidthDp >= 720 && cfg.screenHeightDp >= 360 &&
            cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val show = nexusPanelRequested && wide &&
            commManager.connectionState.value is CommManager.ConnectionState.TransportStarted &&
            findViewById<View>(R.id.loading_overlay)?.visibility != View.VISIBLE &&
            !App.isPiPActive && !settings.hudMirroring &&
            !LockedInputPolicy.engaged && nightOverlay?.visibility != View.VISIBLE &&
            dimmerView?.visibility != View.VISIBLE
        val desired = if(show) View.VISIBLE else View.GONE
        if(show) {
            val width = (cfg.screenWidthDp * .28f).toInt().coerceIn(210, 300)
            val pixels = (width * resources.displayMetrics.density).toInt()
            if(panel.layoutParams.width != pixels) panel.layoutParams = panel.layoutParams.apply { this.width = pixels }
        }
        if(panel.visibility != desired) panel.visibility = desired
    }

    private fun setNexusPanel(enabled: Boolean) {
        nexusPanelRequested = enabled
        nexusPrefs.edit().putBoolean("enabled", enabled).apply()
        updateNexusPanel()
    }

    private fun attachNexusPanel() {
        val parent = findViewById<android.widget.LinearLayout>(R.id.nexus_projection_root)
        // Full-size stock projection remains one Back-menu tap away. Keep split view opt-in until
        // the physical display's geometry has been tested.
        nexusPanelRequested = nexusPrefs.getBoolean("enabled", false)
        val panel = com.andrerinas.openheadunit.view.NexusPanel(this, { key ->
            if(!LockedInputPolicy.engaged && commManager.connectionState.value is CommManager.ConnectionState.TransportStarted) {
                if(key == android.view.KeyEvent.KEYCODE_SEARCH) commManager.sendToggleVoiceAssistant()
                else {
                    commManager.sendLogicalKey(key, true, source = "nexus-panel")
                    commManager.sendLogicalKey(key, false, source = "nexus-panel")
                }
            }
        }, { setNexusPanel(false) })
        nexusPanel = panel
        panel.visibility = View.GONE
        parent.addView(panel, android.widget.LinearLayout.LayoutParams(0, -1))
        updateNexusPanel()
        // The video loading overlay is hidden on first frame, independently of connection state.
        // A layout callback reevaluates the panel without polling the transport.
        findViewById<View>(R.id.loading_overlay)?.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> updateNexusPanel() }
        parent.viewTreeObserver.addOnGlobalLayoutListener { if(nexusPanel === panel) updateNexusPanel() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                kotlinx.coroutines.flow.combine(
                    App.provide(this@AapProjectionActivity).nightOverlayState.content,
                    commManager.connectionState
                ) { content, connection -> Pair(content, connection is CommManager.ConnectionState.TransportStarted) }
                    .collect { (content, ready) ->
                        panel.connection(ready)
                        panel.render(content)
                        updateNexusPanel()
                    }
            }
        }
    }
''')
    s=replace_once(s,'setContentView(R.layout.activity_headunit)','setContentView(R.layout.activity_headunit)\n        attachNexusPanel()')
    s=replace_once(s,'night.onHidden = { commManager.dimState.resumeAfterOverlay() }','night.onHidden = { commManager.dimState.resumeAfterOverlay(); updateNexusPanel() }')
    s=replace_once(s,'App.isPiPActive = isInPictureInPictureMode','App.isPiPActive = isInPictureInPictureMode\n        updateNexusPanel()')
    s=replace_once(s,'super.onConfigurationChanged(newConfig)\n        nightOverlay?.updateTextSizes()','super.onConfigurationChanged(newConfig)\n        updateNexusPanel()\n        nightOverlay?.updateTextSizes()')
    s=replace_once(s,'LockedInputPolicy.engaged = engage\n        AppLog.i','LockedInputPolicy.engaged = engage\n        updateNexusPanel()\n        AppLog.i')
    s=replace_once(s,'nightOverlay?.takeIf { it.visibility == View.VISIBLE }?.let {\n            it.dispatchTouchEvent(ev)\n            return true\n        }\n        touchOverlayView?', '''nightOverlay?.takeIf { it.visibility == View.VISIBLE }?.let {
            it.dispatchTouchEvent(ev)
            return true
        }
        if(ev.actionMasked == MotionEvent.ACTION_DOWN) {
            val panel = nexusPanel
            val xy = IntArray(2)
            panel?.getLocationInWindow(xy)
            nexusPanelTouch = panel?.visibility == View.VISIBLE &&
                ev.x >= xy[0] && ev.x < xy[0] + panel.width &&
                ev.y >= xy[1] && ev.y < xy[1] + panel.height
        }
        if(nexusPanelTouch) {
            val handled = super.dispatchTouchEvent(ev)
            if(ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL) nexusPanelTouch = false
            return handled || true
        }
        touchOverlayView?''')
    s=replace_once(s,').map(::exitOption)\n\n        val adapter', ''').map(::exitOption) + listOf(
            ExitOption(if(nexusPanelRequested) R.string.nexus_full_map else R.string.nexus_split_view,
                R.drawable.ic_settings_quick, Color.LTGRAY)
        )

        val adapter''')
    s=replace_once(s,'R.string.switch_driver -> {\n                        switchDriver()\n                    }','R.string.switch_driver -> {\n                        switchDriver()\n                    }\n                    R.string.nexus_full_map -> setNexusPanel(false)\n                    R.string.nexus_split_view -> setNexusPanel(true)')
    s=replace_once(s,'            show()\n        }\n    }\n\n    override fun onSurfaceCreated','            show()\n        }\n        updateNexusPanel()\n    }\n\n    override fun onSurfaceCreated')
    s=replace_once(s,'AppLog.i("AapProjectionActivity: dimmer off")\n        }\n    }','AppLog.i("AapProjectionActivity: dimmer off")\n        }\n        updateNexusPanel()\n    }')
    s=replace_once(s,'override fun onDestroy() {\n        clearTwoFingerTracking()','override fun onDestroy() {\n        nexusPanel?.close()\n        nexusPanel = null\n        clearTwoFingerTracking()')
    # Keep Kotlin compiler smart-cast independent of nullable Java view and avoid a constant condition.
    s=s.replace('panel?.visibility == View.VISIBLE &&','panel != null && panel.visibility == View.VISIBLE &&').replace('val handled = super.dispatchTouchEvent(ev)\n            if(ev.actionMasked','super.dispatchTouchEvent(ev)\n            if(ev.actionMasked').replace('return handled || true','return true')
    return s
edit(code/"aap/AapProjectionActivity.kt",activity)
# Source-owned UI and localized strings.
import shutil
here=Path(__file__).resolve().parent
shutil.copyfile(here/"NexusPanel.kt",code/"view/NexusPanel.kt")
shutil.copyfile(here/"NexusPlaybackClock.kt",code/"view/NexusPlaybackClock.kt")
shutil.copyfile(here/"NexusPlaybackClockTest.kt",root/"app/src/test/java/com/andrerinas/openheadunit/view/NexusPlaybackClockTest.kt")
for folder, entries in {
    "values":{"nexus_media":"Now playing","nexus_album_cover":"Album cover","nexus_previous":"Previous track","nexus_play":"Play","nexus_pause":"Pause","nexus_next":"Next track","nexus_full_map":"Full Android Auto screen","nexus_next_turn":"Next turn","nexus_no_track":"No track playing","nexus_split_view":"Nexus split cockpit","nexus_map":"Open navigation","nexus_phone":"Open phone","nexus_voice":"Voice assistant"},
    "values-tr":{"nexus_media":"Şimdi çalıyor","nexus_album_cover":"Albüm kapağı","nexus_previous":"Önceki parça","nexus_play":"Oynat","nexus_pause":"Duraklat","nexus_next":"Sonraki parça","nexus_full_map":"Tam Android Auto ekranı","nexus_next_turn":"Sonraki dönüş","nexus_no_track":"Müzik bekleniyor","nexus_split_view":"Nexus bölünmüş kokpit","nexus_map":"Navigasyonu aç","nexus_phone":"Telefonu aç","nexus_voice":"Sesli asistan"}
}.items():
    p=res/folder/"nexus_strings.xml"
    p.write_text("<resources>\n"+"\n".join('    <string name="%s">%s</string>'%(k,v) for k,v in entries.items())+"\n</resources>\n",encoding="utf-8")
# Targeted regression tests for actual AA payload fields and state retirement.
test=root/"app/src/test/java/com/andrerinas/openheadunit/aap/NexusPanelStateTest.kt"
test.write_text("""package com.andrerinas.openheadunit.aap
import com.andrerinas.openheadunit.aap.protocol.proto.MediaPlayback
import com.google.protobuf.ByteString
import org.junit.Assert.*
import org.junit.Test
class NexusPanelStateTest {
    @Test fun liveMetadataAndSourceClearOnDisconnect() {
        val state=NightOverlayState(); val session=AaPresentationSession(); state.begin(session)
        state.metadata(session,MediaPlayback.MediaMetaData.newBuilder().setSong("Song").setArtist("Artist").setDurationSeconds(120).setAlbumArt(ByteString.copyFromUtf8("image")).build())
        state.playback(session,MediaPlayback.MediaPlaybackStatus.newBuilder().setMediaSource("Spotify").setPlaybackSeconds(25).setState(MediaPlayback.MediaPlaybackStatus.State.PLAYING).build())
        assertEquals("Spotify",state.content.value.source); assertEquals(120L,state.content.value.durationSeconds); assertEquals(25L,state.content.value.positionSeconds)
        assertEquals("image",state.content.value.artwork.toStringUtf8()); assertEquals(true,state.content.value.isPlaying)
        state.playback(session,MediaPlayback.MediaPlaybackStatus.newBuilder().setPlaybackSeconds(26).build())
        assertEquals(true,state.content.value.isPlaying)
        state.close(session); assertEquals(NightOverlayState.Content(),state.content.value)
    }
    @Test fun sameTitleDifferentArtistResetsPosition() {
        val state=NightOverlayState(); val session=AaPresentationSession(); state.begin(session)
        state.metadata(session,MediaPlayback.MediaMetaData.newBuilder().setSong("Same").setArtist("First").build())
        state.playback(session,MediaPlayback.MediaPlaybackStatus.newBuilder().setPlaybackSeconds(40).build())
        state.metadata(session,MediaPlayback.MediaMetaData.newBuilder().setSong("Same").setArtist("Second").build())
        assertEquals(0L,state.content.value.positionSeconds)
    }
    @Test fun newTrackClearsPreviousArtworkAndPosition() {
        val state=NightOverlayState(); val session=AaPresentationSession(); state.begin(session)
        state.metadata(session,MediaPlayback.MediaMetaData.newBuilder().setSong("Old").setAlbumArt(ByteString.copyFromUtf8("image")).build())
        state.playback(session,MediaPlayback.MediaPlaybackStatus.newBuilder().setPlaybackSeconds(40).build())
        state.metadata(session,MediaPlayback.MediaMetaData.newBuilder().setSong("New").build())
        assertEquals(0L,state.content.value.positionSeconds); assertEquals(ByteString.EMPTY,state.content.value.artwork)
    }
}
""",encoding="utf-8")
import xml.etree.ElementTree as ET
for p in res.glob("**/*.xml"): ET.parse(p)
print("Nexus cockpit source prepared; original projection surface preserved.")

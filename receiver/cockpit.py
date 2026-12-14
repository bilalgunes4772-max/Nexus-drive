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
def shell(s):
    s=replace_once(s,'<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"\n    android:id="@+id/nexus_projection_root"','<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android" android:orientation="vertical" android:layout_width="match_parent" android:layout_height="match_parent" android:background="#090D13">\n<LinearLayout\n    android:id="@+id/nexus_projection_root"')
    s=replace_once(s,'android:orientation="horizontal"\n    android:layout_width="match_parent"\n    android:layout_height="match_parent"','android:orientation="horizontal"\n    android:layout_width="match_parent"\n    android:layout_height="0dp" android:layout_weight="1"')
    return s.rstrip()+"\n</LinearLayout>\n"
edit(res/"layout/activity_headunit.xml",shell)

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
    private var nexusGreeting: com.andrerinas.openheadunit.view.NexusGreeting? = null
    private var nexusPanelRequested = true
    private var nexusMapOpened = false
    private val nexusPrefs by lazy { getSharedPreferences("nexus_cockpit", MODE_PRIVATE) }

    private fun updateNexusPanel() {
        val panel = nexusPanel ?: return
        val cfg = resources.configuration
        val panelWidth = com.andrerinas.openheadunit.view.NexusLayoutPolicy.panelWidth(cfg.screenWidthDp, cfg.screenHeightDp)
        val wide = panelWidth > 0 && cfg.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val show = nexusPanelRequested && wide &&
            commManager.connectionState.value is CommManager.ConnectionState.TransportStarted &&
            findViewById<View>(R.id.loading_overlay)?.visibility != View.VISIBLE &&
            !App.isPiPActive && !settings.hudMirroring &&
            !LockedInputPolicy.engaged && nightOverlay?.visibility != View.VISIBLE &&
            dimmerView?.visibility != View.VISIBLE
        val desired = if(show) View.VISIBLE else View.GONE
        if(show) {
            val pixels = (panelWidth * resources.displayMetrics.density).toInt()
            if(panel.layoutParams.width != pixels) panel.layoutParams = panel.layoutParams.apply { this.width = pixels }
        }
        if(panel.visibility != desired) panel.visibility = desired
        nexusGreeting?.let { if(it.visibility != desired) it.visibility = desired }
        if(show && !nexusMapOpened) {
            nexusMapOpened = true
            // Request the genuine phone-rendered navigation app once per connection.
            commManager.send(65538, true)
            commManager.send(65538, false)
        }
        if(commManager.connectionState.value !is CommManager.ConnectionState.TransportStarted) nexusMapOpened = false
    }

    private fun setNexusPanel(enabled: Boolean) {
        nexusPanelRequested = enabled
        nexusPrefs.edit().putBoolean("enabled", enabled).apply()
        updateNexusPanel()
    }

    private fun attachNexusPanel() {
        val parent = findViewById<android.widget.LinearLayout>(R.id.nexus_projection_root)
        // Default to Nexus layout on supported wide displays; retain explicit full-screen choice.
        nexusPanelRequested = nexusPrefs.getBoolean("enabled", true)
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
        val shell = parent.parent as android.widget.LinearLayout
        val header = com.andrerinas.openheadunit.view.NexusGreeting(this)
        nexusGreeting = header
        header.visibility = View.GONE
        shell.addView(header, 0, android.widget.LinearLayout.LayoutParams(-1, (52 * resources.displayMetrics.density).toInt()))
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
            val xy = IntArray(2)
            nexusPanelTouch = listOfNotNull(nexusPanel, nexusGreeting).any { local ->
                local.getLocationInWindow(xy)
                local.visibility == View.VISIBLE &&
                    ev.x >= xy[0] && ev.x < xy[0] + local.width &&
                    ev.y >= xy[1] && ev.y < xy[1] + local.height
            }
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
    s=replace_once(s,'override fun onDestroy() {\n        clearTwoFingerTracking()','override fun onDestroy() {\n        nexusPanel?.close()\n        nexusPanel = null\n        nexusGreeting = null\n        clearTwoFingerTracking()')
    # Keep Kotlin compiler smart-cast independent of nullable Java view and avoid a constant condition.
    s=s.replace('panel?.visibility == View.VISIBLE &&','panel != null && panel.visibility == View.VISIBLE &&').replace('val handled = super.dispatchTouchEvent(ev)\n            if(ev.actionMasked','super.dispatchTouchEvent(ev)\n            if(ev.actionMasked').replace('return handled || true','return true')
    return s
edit(code/"aap/AapProjectionActivity.kt",activity)
# Source-owned UI and localized strings.
import shutil
here=Path(__file__).resolve().parent
shutil.copyfile(here/"NexusPanel.kt",code/"view/NexusPanel.kt")
shutil.copyfile(here/"NexusGreeting.kt",code/"view/NexusGreeting.kt")
for folder, greet, drive in [("values","Hello Bilal","Enjoy your drive"),("values-tr","Merhaba Bilal","İyi sürüşler")]:
    (res/folder/"nexus_greeting.xml").write_text('<resources><string name="nexus_greeting">'+greet+'</string><string name="nexus_good_drive">'+drive+'</string></resources>',encoding="utf-8")
shutil.copyfile(here/"NexusPlaybackClock.kt",code/"view/NexusPlaybackClock.kt")
shutil.copyfile(here/"NexusLayoutPolicy.kt",code/"view/NexusLayoutPolicy.kt")
shutil.copyfile(here/"NexusLayoutPolicyTest.kt",root/"app/src/test/java/com/andrerinas/openheadunit/view/NexusLayoutPolicyTest.kt")
shutil.copyfile(here/"NexusPlaybackClockTest.kt",root/"app/src/test/java/com/andrerinas/openheadunit/view/NexusPlaybackClockTest.kt")
for folder, entries in {
    "values":{"nexus_media":"Now playing","nexus_album_cover":"Album cover","nexus_previous":"Previous track","nexus_play":"Play","nexus_pause":"Pause","nexus_next":"Next track","nexus_full_map":"Full Android Auto screen","nexus_next_turn":"Next turn","nexus_no_track":"No track playing","nexus_split_view":"Nexus split cockpit","nexus_map":"Open navigation","nexus_phone":"Open phone","nexus_voice":"Voice assistant"},
    "values-tr":{"nexus_media":"Şimdi çalıyor","nexus_album_cover":"Albüm kapağı","nexus_previous":"Önceki parça","nexus_play":"Oynat","nexus_pause":"Duraklat","nexus_next":"Sonraki parça","nexus_full_map":"Tam Android Auto ekranı","nexus_next_turn":"Sonraki dönüş","nexus_no_track":"Müzik bekleniyor","nexus_split_view":"Nexus bölünmüş kokpit","nexus_map":"Navigasyonu aç","nexus_phone":"Telefonu aç","nexus_voice":"Sesli asistan"}
}.items():
    p=res/folder/"nexus_strings.xml"
    p.write_text("<resources>\n"+"\n".join('    <string name="%s">%s</string>'%(k,v) for k,v in entries.items())+"\n</resources>\n",encoding="utf-8")

# Original, consistent local cockpit icon set.
for name, path_data in {"nexus_ic_play":"M8,5 L19,12 L8,19 Z","nexus_ic_pause":"M7,5 H10 V19 H7 Z M14,5 H17 V19 H14 Z","nexus_ic_prev":"M6,5 H8 V19 H6 Z M19,5 L9,12 L19,19 Z","nexus_ic_next":"M16,5 H18 V19 H16 Z M5,5 L15,12 L5,19 Z","nexus_ic_expand":"M4,4 H10 V6 H6 V10 H4 Z M14,4 H20 V10 H18 V6 H14 Z M4,14 H6 V18 H10 V20 H4 Z M18,14 H20 V20 H14 V18 H18 Z","nexus_ic_nav":"M12,3 L21,21 L12,17 L3,21 Z","nexus_ic_phone":"M6.6,3.6 L10,7 L8,10 C9.5,13 11,14.5 14,16 L17,14 L20.4,17.4 L19,20 C11,22 2,13 4,5 Z","nexus_ic_voice":"M12,3 C10.3,3 9,4.3 9,6 V11 C9,12.7 10.3,14 12,14 C13.7,14 15,12.7 15,11 V6 C15,4.3 13.7,3 12,3 Z M5,11 H7 C7,14 9,16 12,16 C15,16 17,14 17,11 H19 C19,15 16.5,17.5 13,18 V21 H11 V18 C7.5,17.5 5,15 5,11 Z"}.items():
    (res/"drawable"/(name+".xml")).write_text('<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24"><path android:fillColor="#FFFFFF" android:pathData="'+path_data+'"/></vector>',encoding="utf-8")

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

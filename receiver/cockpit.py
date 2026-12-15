#!/usr/bin/env python3
"""Nexus edge-to-edge projection: one phone-rendered player and full canvas."""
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
# Keep upstream activity_headunit.xml untouched: one full-window projection surface.
# No second player, no greeting row, no sibling reducing the viewport.
# Session owner checks are retained; stale and retired sessions still clear/reject updates.
def state(s):
    s=replace_once(s,'val isPlaying: Boolean? = null','val isPlaying: Boolean? = null,\n        val source: String = "",\n        val durationSeconds: Long = 0,\n        val positionSeconds: Long = 0,\n        val artwork: com.google.protobuf.ByteString = com.google.protobuf.ByteString.EMPTY')
    s=replace_once(s,'artist = metadata.artist.trim()','artist = metadata.artist.trim(),\n            durationSeconds = if(metadata.hasDurationSeconds()) metadata.durationSeconds.toLong() and 0xffffffffL else 0,\n            positionSeconds = if(mutableContent.value.title == metadata.song.trim() && mutableContent.value.artist == metadata.artist.trim()) mutableContent.value.positionSeconds else 0,\n            artwork = metadata.albumArt.takeIf { it.size() <= 1024 * 1024 } ?: com.google.protobuf.ByteString.EMPTY')
    s=replace_once(s,'if (owner !== session || !session.isActive || !status.hasState()) return\n        mutableContent.value = mutableContent.value.copy(\n            isPlaying = status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING\n        )','if (owner !== session || !session.isActive) return\n        val old = mutableContent.value\n        mutableContent.value = old.copy(\n            isPlaying = if(status.hasState()) status.state == MediaPlayback.MediaPlaybackStatus.State.PLAYING else old.isPlaying,\n            source = if(status.hasMediaSource()) status.mediaSource.trim() else old.source,\n            positionSeconds = if(status.hasPlaybackSeconds()) status.playbackSeconds.toLong() and 0xffffffffL else old.positionSeconds\n        )')
    return s
edit(code/"aap/NightOverlayState.kt",state)
# Invalidate the previously cached split viewport once, before the first handshake.
# Keep user-selected physical cutout/manual inset policy; no stretch/crop override.
def migrate_canvas(s):
    return replace_once(s, "        val settings = Settings(this) // Create a Settings instance", """        val settings = Settings(this) // Create a Settings instance
        val nexusGeometry = getSharedPreferences("nexus_projection_geometry", MODE_PRIVATE)
        if (!nexusGeometry.getBoolean("full_canvas_v1", false)) {
            settings.cachedSurfaceWidth = 0
            settings.cachedSurfaceHeight = 0
            settings.cachedSurfaceSettingsHash = 0
            settings.fullscreenMode = Settings.FullscreenMode.IMMERSIVE
            settings.videoFitMode = Settings.VideoFitMode.CONTAIN
            nexusGeometry.edit().putBoolean("full_canvas_v1", true).apply()
        }""")
edit(code/"App.kt", migrate_canvas)
# Source-owned UI and localized strings.
import shutil
here=Path(__file__).resolve().parent
shutil.copyfile(here/"NexusPlaybackClock.kt",code/"view/NexusPlaybackClock.kt")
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
projection_xml = ET.parse(res/"layout/activity_headunit.xml").getroot()
android = "{http://schemas.android.com/apk/res/android}"
assert projection_xml.tag == "FrameLayout"
assert projection_xml.attrib[android+"id"] == "@+id/container"
assert projection_xml.attrib[android+"layout_width"] == "match_parent"
assert projection_xml.attrib[android+"layout_height"] == "match_parent"
projection_activity = (code/"aap/AapProjectionActivity.kt").read_text(encoding="utf-8")
assert "attachNexusPanel" not in projection_activity and "nexusGreeting" not in projection_activity
print("Full projection layout verified: no independent player or header.")

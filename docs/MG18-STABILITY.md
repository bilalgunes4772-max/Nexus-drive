# Nexus Drive — MG18 stability engineering (2026-12-15)

## Evidence and limits
User reports: wireless conflicts with ZLink, unconvincing cockpit, unit once froze before installing latest APK. Screenshots showed MG18 Bluetooth and AndroidAP_3035; these are names, not chipset or firmware evidence. Earlier video does not establish foreground package. No hardware log available. Do not flash firmware, root, kill vendor daemons, force a radio reset, or disable ZLink automatically.

## Receiver selection
Current pinned Open Headunit revision cc94fb39645516118ef29603c63e5a9b4a6f4fd4 (upstream main at review) is newer than release v.4.2.0 (2026-12-11). Retain as baseline, not as a stability guarantee. It supports vendor modules, native hotspot and P2P. CarLink/DiAuto (AGPL-3.0) is a separate comparison candidate; modular app/core architecture but limited documented device testing and its own wireless/HFP failures. LibAuto is wired-first; UniPlay early alpha; OpenAuto/AASDK primarily Linux. None proves MG18 compatibility.

- https://github.com/andreknieriem/open-headunit/wiki/Wireless
- https://github.com/andreknieriem/open-headunit/issues/1082
- https://github.com/andreknieriem/open-headunit/issues/1104
- https://github.com/F-e-n-y-x/CarLink/blob/main/docs/INTEGRATION.md
- https://github.com/F-e-n-y-x/CarLink/blob/main/docs/TROUBLESHOOTING.md
- https://github.com/stf-ftw/LibAuto
- https://github.com/f1xpl/openauto
- https://github.com/Sienz16/uniplay
- https://developers.google.com/cars/design/android-auto/about-android-auto

## Architecture
Separate hardware capability profile, transport ownership, projection engine, presentation state, local UI and OTA. A single session controller should own transitions IDLE -> PREFLIGHT -> BT -> NETWORK -> PROJECTION -> ACTIVE -> TEARDOWN; only one attempt at a time, bounded timeout, no background radio operation before permission and explicit setup. A verified route may later be authorized for automatic reconnect. Never treat ACL pairing as completed Android Auto. Distinguish standard Android radio, verified external module bridge and unavailable module. Prefer existing head-unit hotspot only if its actual interface and credentials are validated; Wi-Fi Direct is fallback only when supported. Don't fight ZLink for same HFP/network: require manual stop of competing projection for controlled test. Stock radio/phone functionality should remain intact.

This branch implements only an initial manual-start native radio guard and removes the Nexus forced auto-reconnect default. It deliberately does NOT claim that it detects all OEM conflicts or fixes the MG18 firmware. The new policy unit test is staged; build/device tests pending. The release workflow remains main-only; no OTA published from this branch.

## Device evidence (one parked session)
From head-unit Settings > About: actual build/model, Android/API, MCU, CPU/board, resolution and density; current Nexus Settings > Export Logs after a connection attempt, redact addresses/SSID/passwords/personal data before sharing. Compare known working ZLink behavior with Nexus after ZLink auto-connect turned off and app stopped (not uninstalled), and check foreground app via recent tasks. Collect timestamps and failure stage. Existing headset pairing is not proof of vendor transport. No APK reinstall required to collect these details.

## Acceptance gates
1. Cold boot and ACC/sleep resume without starting or wedging radio when not requested (10 cycles).
2. Exclusive receiver use, reconnect after disconnect, cancel during each stage; no stale group/attempt, preserve normal OEM calls.
3. Manual native hotspot or P2P validated on MG18; repeat reconnect 10 times; 30 minute session; record failures and recovery, no freeze.
4. Maps route, source switching Spotify/YouTube Music, album art, audio focus, incoming/outgoing calls and microphone, touch alignment on actual display. Use H.264/720p/30fps as a conservative candidate, not as measured device capability.
5. Local cockpit: genuine phone-rendered projection surface, independently designed right-side media/actions panel, no duplicate status labels; full-screen fallback, accurate input mapping, no overlays hiding safety alerts. Android Auto internal UI is phone-owned; complete replacement of Google Maps layout is not provided by receiver engines.
6. OTA signed release only after compile/test and device acceptance. Maintain current production package and key, no secret handling changes.

## Release decision
Do not replace existing stable-published APK with unverified branch. First obtain device evidence, then compare transports in isolated tests. Evaluate separate receiver-process architecture against baseline before selecting migration. A successful Gradle build is not a hardware reliability test.

## K706 candidate profile
K706 and QF001 are now plausible, not confirmed. A QF001 UIS7862A Wi-Fi Direct issue was reported and later closed as working: https://github.com/andreknieriem/open-headunit/issues/703 . QF K706 field notes: https://github.com/mason-coks/qf-headunit-notes . No system modifications from that repository are applied. Long-press Bluetooth for read-only hardware details and a choice between existing system hotspot and Wi-Fi Direct. Both profiles request H.264, 720p/30, SurfaceView, contained image, no forced software decoder. Changes are explicit and refused while connection state is active. This is a conservative candidate, not a proven solution. Branch builds are debug only; no signing or OTA from this branch. Device test remains necessary.

## Bounded native bring-up
A 90-second startup watchdog releases an idle, still-owned launcher when no transport is established. If the socket is busy, it waits up to 30 seconds for a terminal state without tearing down a negotiating or live session. Native P2P is refused when the existing hotspot is detected or the probe throws; the Android probe can still miss a vendor-managed AP. Added pure policy tests. No factory service is stopped, and complete ZLink conflict detection is not claimed.

## Cockpit visual revision
Native media panel now uses an understated neutral palette, rounded cover, separate elapsed/total labels, a custom thin progress track, prominent playback control, touch feedback, system day/night configuration at creation, and an artwork-derived accent sampled off the UI thread. Compact sizing preserves controls and hides duplicate turn details when space is limited. The independent projected surface remains unchanged; layout policy tests guarantee a nominal 400dp map allocation on supported sizes. Not a real-device visual validation.

## Approved two-card design
Local header has a static lightweight horizon illustration, personalized greeting and real clock. The media side is one cover-tinted card without weather, connection, quick-app or duplicate route cards. Actual phone-rendered map remains in the independent surface with original navigation controls. Only supported playback commands are exposed. The mockup's red map route, custom left rail, favorite/shuffle/repeat and 3D map styling are not implemented by this change; the phone controls its projection. Layout retains a 400dp nominal map allocation; hardware touch and rendering still require verification. Debug-only branch, no OTA promotion.

## Edge-to-edge revision — user feedback
Supersedes the two-card mockup. The extra native music panel and separate greeting header are not injected or compiled. Restore upstream match-parent projection and normal input dispatch; the phone-rendered Android Auto dashboard provides the only music card. One-time migration invalidates cached split canvas dimensions and selects immersive system bars plus contained video (no distortion or cropping). Manual physical insets are preserved. Existing settings can be adjusted afterward. The phone owns layout, colors, media card placement, and its greeting/status elements; these cannot be restyled by the receiver. Full physical screen coverage remains dependent on negotiated video aspect ratio, cutout, OS, and actual device. Keep existing K706 transport guards and OTA code. This remains the isolated debug channel until device verification.

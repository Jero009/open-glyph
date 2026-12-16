# Open Glyph: Requirements

Status: **IMPLEMENTED — v1.0.0 (versionCode 2), branch `feature/polish`.** Date: 2026-12-16.
Name: Open Glyph. Licence: MIT. Repo: `github.com/Jero009/open-glyph`.
Primary target: Nothing Phone (4a) Pro, Glyph Matrix 13x13, AOD toys only, no Glyph Button.
TODO (later): Nothing Phone (3), 25x25, Glyph Button toys.

Every requirement below is ticked ✅ with the file that implements it. Deviations are
noted inline and recorded as decisions in section 10.

## 1. Goal

A free, open source Android app that recreates every feature of Glyph Toybox 3.0
(com.singularityux.glyphtoybox, Play Store, updated 2026-11-28, rating 4.7): Arcade games, Glyph Toys,
status glyphs, tools, Always-On glyphs and home screen widgets. Built for the Phone (4a) Pro first.
No ads, no in-app purchases, no account, no network permission.

## 2. Reference feature list (Glyph Toybox 3.0, from the Play Store listing and its 7 screenshots)

- Arcade (6 games): Pong (tilt), Tilt Labyrinth (tilt), Hot Potato (shake), Brick Breaker (tilt), Asteroid Dodge (tilt), Reaction Duel (tap).
  "Six games where the lights are the screen. Tilt, shake and tap." Shown for Phone (3) and Phone (4a) Pro.
- Music Visualizer: 5 styles: Bars, EQ, Pulse, Radial, Wave. "Moves with the beat of any app." Shown for both phones.
- Always On: "Clock faces and animations on your Glyph, all day." Designs: Classic, Bold, Retro LCD, Halo, Dive, Rings,
  Equalizer, Heartbeat, Snowflake, plus seasonal sets (Snowman, Tree, and others, 6 per set).
- Glyph Tools: "Torch, Bluetooth, ringer, charging, calls and more, shown on your Glyph." Items: Torch, Bluetooth, Ringer,
  Wi-Fi, Wattage, Do Not Disturb, Hotspot, Airplane, Flip a Coin.
- Download Progress: styles Ring, Fill, Bar, Number, Done (tick). Play Store and browser downloads.
- Widgets: "Your Glyphs and the AOD Gallery, right on the home screen." Glyph widget options: Colours, Invert, Background, Resizable.
  AOD Gallery widget shows the current design name and index ("3 of 6") with previous and next arrows; searchable gallery.
- From the listing text: Call Status animations, charging wattage and live battery current, Pomodoro Timer with seven sounds,
  Essential Voice and voice note visualizer.
- From the 2026-12-03 changelog: state-triggered glyphs (flashlight, battery low, DND, sound mode, Wi-Fi, mobile data, alarms);
  play once or keep on while the state lasts; built-in icon or your own design.
- Residual unknown: the exact items behind "and more" in Tools (likely battery percent, mobile data, alarms). Best effort from
  the listing; Toybox is not installed on Jernej's phone, so no in-app capture is possible.

## 3. Platform facts that constrain the design (verified: official GlyphMatrix Developer Kit README, SDK 2.0)

Phone (4a) Pro (primary):
- Matrix 13x13 (169 LEDs). Device constant `Glyph.DEVICE_25111p`. Matrix length at runtime: `Common.getDeviceMatrixLength()`.
- **Round window (verified on hardware 2026-12-15):** the grid sits behind a circular cut-out; corner LEDs are never visible. Fully safe design zone is the central 9x9 (x and y in 2..10). `Grid.set` clips to the circle; on-screen previews draw only real LEDs.
- Toy types: AOD only. No Glyph Touch, no Glyph Button events. A toy must declare `com.nothing.glyph.toy.aod_support=1`.
- The user selects the AOD toy in Settings > Glyph Interface > Flip to Glyph > Always-on Glyph Toy.
- An AOD toy receives `EVENT_AOD` once per minute while it is the selected toy. Only one toy active at a time.
- Everything that is not an AOD toy is drawn in app mode: `setAppMatrixFrame` / `closeAppMatrix` (system 20250801+).
  Toys have higher priority than app-mode content.
- The structured frame builder defaults to 25x25; size must be set explicitly for 13x13. Max 3 objects per frame (1 per layer).

Both phones:
- A toy is an exported Service with intent action `com.nothing.glyph.TOY`. Required meta-data: `com.nothing.glyph.toy.name`
  (string) and `com.nothing.glyph.toy.image` (drawable). Optional: summary, introduction Activity, `longpress`, `aod_support`.
- Lifecycle: the system binds the toy (onBind starts; onUnbind must stop: turnOff, unInit).
- Rendering: `GlyphMatrixManager.getInstance` -> `init(callback)` -> `onServiceConnected` -> `register(device)` -> `setMatrixFrame(int[n*n])`.
  Structured frames: `GlyphMatrixObject` (1:1 bitmap or text, position, rotation, scale 0-200, brightness 0-255).
- Toys Manager deep link: `com.nothing.thirdparty / com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity` (system 20250829+).
- Permission: `com.nothing.ketchum.permission.ENABLE`. No API key on Android 16+; minimum Android 14 (API 34).
- Debug: `adb shell settings put global nt_glyph_interface_debug_enable 1` (auto-off after 48 h).
- Assumption to confirm: the Phone (4a) Pro runs a system build from 20250829 or later.

Phone (3) (TODO): 25x25, `Glyph.DEVICE_23112`, Glyph Button (short press cycles toys, long press `EVENT_CHANGE`, hold and
release `action_down` / `action_up`), all toy types.

## 4. Users and use cases

- Owner of a Phone (4a) Pro who wants these glyphs for free, without ads or purchases, and wants to modify them.
- Tinkerer or designer who wants to design 13x13 glyphs and preview them off-device (gallery and simulator on any Android device).
- Use cases: an Always-On clock or animation while the phone lies face down; see status glyphs and a custom volume indicator;
  play tilt and shake games looking at the Glyph or the screen; put a glyph on the home screen; run a Pomodoro.

## 5. Scope

- In scope: everything in section 2 on Phone (4a) Pro; gallery and simulator on any Android 14+ device; signed release APKs.
- TODO (after 1.0): Phone (3) support: 25x25 designs, Glyph Button toys (carousel, long press, touch events), Toys Manager flow.
- Out of scope: Glyph light stripe phones, iOS, cloud sync, accounts, a pixel editor (import PNG instead; editor later),
  Nothing brand assets (fonts, icons, artwork).

## 6. Functional requirements

### A. Launcher (in-app)

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| A1 | Device check via SDK: Phone (4a) Pro, Phone (3), or other. | Other device: gallery mode, no crash, clear message. | ✅ `matrix/MatrixController.kt` (`device()`), `ui/MainActivity.kt` — any device runs the gallery/simulator. |
| A2 | Gallery of every design, toy and tool with name, animated matrix preview, summary; preview toggle 13x13 (4a Pro) and 25x25 (Phone 3). | All items present; preview animates on any device. | ✅ `ui/GalleryScreen.kt`, `designs/Design.kt`, `games/Games.kt` — all items, 2 fps live previews at 13x13, search. *Deviation:* 25x25 toggle deferred with Phone (3) (section 5). |
| A3 | Detail page per item: large preview, its settings, activation action ("Set as Always-On Glyph" for AOD designs, switch for tools). | Works on the 4a Pro; manual path shown when the deep link is unavailable. | ✅ `ui/DesignDetailScreen.kt`, `ui/ToolDetailScreen.kt` — "Set as Always-On Glyph", settings button + Toys Manager deep link, toast fallback (`ui_unavailable`). |
| A4 | Switch for each tool (visualizer, call, battery, download, volume, triggers); runtime permission prompts only when a tool is first enabled. | Each tool can be turned on and off independently. | ✅ `ui/ToolDetailScreen.kt`; permissions requested on enable in `tools/visualizer/VisualizerService.kt`, `tools/downloads/DownloadListenerService.kt`, `status/TriggerService.kt`. |
| A5 | Settings: global brightness, AOD design choice, volume indicator style, language (EN, SL), import custom glyph (PNG). | Persisted across restarts. | ✅ `ui/SettingsScreen.kt`, `data/Settings.kt` (SharedPreferences). *Deviation:* language picker dropped — English only (decision Q8, 2026-12-16). |
| A6 | Onboarding: 3 short screens on the Always-On Glyph path (Settings > Glyph Interface > Flip to Glyph), app-mode tools, and the matrix. | Shown once; reachable from settings. | ✅ `ui/OnboardingScreen.kt` (3 steps, shown once, reopened from settings/about). |

### B. Always-On toys (AOD; the only toy type on the 4a Pro)

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| B1 | One AOD Gallery toy (`aod_support=1`, registered for `Glyph.DEVICE_25111p`) that renders the selected design. Designs: Classic (analog clock), Bold (digital), Retro LCD (dot digits plus date), Halo, Dive, Rings, Equalizer, Heartbeat, Snowflake, and seasonal sets (Snowman, Tree, 4 more) with 6 designs per set. | Renders on the AOD at 13x13; all designs present. | ✅ `aod/AodGalleryToyService.kt`, `designs/Design.kt` (15 designs: 3 clocks, 6 ambient, 6 seasonal), `AndroidManifest.xml` (`aod_support=1`). |
| B2 | Redraw only on `EVENT_AOD` (once a minute) and on bind; on unbind turnOff and unInit; survives the Glyph service disconnecting. | No per-second wake-ups; no leaked handlers after 20 bind and unbind cycles. | ✅ `aod/AodGalleryToyService.kt` (redraw on `EVENT_AOD` + bind; `turnOff`/`unInit` on unbind; re-init on reconnect). |
| B3 | Design selection in-app and from the AOD Gallery widget (previous and next, name and "n of m"); searchable design list. | Change applies within one `EVENT_AOD`. | ✅ `ui/DesignDetailScreen.kt` + `widget/AodGalleryWidget.kt` (name, "n of m", prev/next); search in `ui/GalleryScreen.kt`. |

### C. Interactive toys (in-app on the 4a Pro, app mode; Phone 3 button variants are TODO)

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| C1 | Flip a Coin: shake or tap flips with a short animation and shows HEADS or TAILS (icon and text) on matrix and screen. | Result random; repeatable; stops cleanly when the screen closes. | ✅ `games/Coin.kt`, `games/GameScreen.kt`. |
| C2 | Pomodoro: start, pause and reset in-app and from the notification; work and break lengths configurable (default 25/5); shows remaining minutes plus a progress ring; on phase end plays one of 7 bundled sounds and flashes. Timer keeps running when the app is closed (notification shows time; matrix hold refresh every 30 s). | Accurate within 1 s; sound on end; state survives process death. | ✅ `tools/pomodoro/PomodoroService.kt`, `tools/pomodoro/PomodoroLogic.kt`, `res/raw/sound1..7.wav` (CC0, `tools/gen_sounds.py`), WAV preview in `ui/ToolDetailScreen.kt`. |
| C3 | Arcade: Pong, Tilt Labyrinth, Hot Potato, Brick Breaker, Asteroid Dodge, Reaction Duel, each rendered at 13x13 in app mode while the app is in the foreground. Controls: tilt (accelerometer), shake, tap on screen. Screen mirrors the matrix. | Each game playable end to end; 15 fps or better; no sensor listener left after the game exits. | ✅ `games/Pong.kt`, `games/Labyrinth.kt`, `games/HotPotato.kt`, `games/Brick.kt`, `games/Asteroid.kt`, `games/Reaction.kt`, registry `games/Games.kt`, loop + lifecycle `games/GameScreen.kt` (15 fps, sensors released on exit). |

### D. Status glyphs (triggers, app mode)

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| D1 | Triggers: torch, DND, ringer mode (silent/vibrate), Wi-Fi, Bluetooth, hotspot, airplane mode, mobile data, battery low (threshold, default 15%), alarm set or firing, charging started, incoming and ongoing call. | Each trigger fires within 1 s of the state change. | ✅ `status/Triggers.kt` (torch, DND, ringer, Wi-Fi, Bluetooth, hotspot, airplane, mobile data, battery low, alarm, charging), calls via `status/CallStatus.kt`. |
| D2 | Per trigger: mode "flash" (play once, about 1.5 s) or "hold" (persist while the state lasts, low brightness, refresh every 2 s); on/off switch. | Setting takes effect immediately. | ✅ `status/StatusTools.kt` (flash/hold modes), per-trigger switch + mode picker in `ui/ToolDetailScreen.kt`. |
| D3 | Per trigger: built-in icon or imported PNG (any square image, auto-thresholded), optional invert. | Custom image renders recognizably at 13x13. | ✅ `status/TriggerIcons.kt` (13x13 built-ins), custom glyph via `import/PngImport.kt`, invert toggle in `ui/ToolDetailScreen.kt`. |
| D4 | Listener: a foreground service (persistent notification "Open Glyph active") holds receivers and callbacks; starts on boot when enabled; stops completely when disabled. | No listener registered when disabled (verified with dumpsys). | ✅ `status/TriggerService.kt` (foreground service + all receivers; `BootReceiver` in the same file), declared in `AndroidManifest.xml`. |
| D5 | Honest limitation: app-mode glyphs do not show while an AOD toy or the system owns the matrix. The app explains this. | Documented in-app and in README. | ✅ `ui/OnboardingScreen.kt` (step 3), README "Honest limitation". |

### E. Tools (app mode, continuous)

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| E1 | Music Visualizer: 5 styles: Bars, EQ, Pulse, Radial, Wave; reacts to audio from any app. Capture route decided by spike S3 (AudioPlaybackCapture preferred, mic fallback with a clear explanation). | Moves with Spotify and YouTube in the foreground; no audio stored or transmitted. | ✅ `tools/visualizer/Visualizer.kt` (5 styles), `tools/visualizer/VisualizerService.kt` (AudioPlaybackCapture, mic fallback); spike S1/S2 confirmed app mode works. |
| E2 | Call status: ringing animation while RINGING, pulse while in a call, stops on IDLE. | Verified with a test call. | ✅ `status/CallStatus.kt` (expanding arcs while ringing, pulse in call, stops on idle). |
| E3 | Battery and charging: battery percent glyph on request and when charging starts; while charging, live wattage (V x I) and current, refreshed every 1 s. | Values match the system battery UI within tolerance. | ✅ `status/BatteryTool.kt` (percent flash on charging start, live wattage 1 decimal + mA). |
| E4 | Download progress: Play Store and browser downloads; styles Ring, Fill, Bar, Number, Done (tick). Source: NotificationListenerService (spike S4). | Works for a Play Store app and a Chrome download. | ✅ `tools/downloads/Downloads.kt` (styles + done tick), `tools/downloads/DownloadListenerService.kt`. |
| E5 | Voice visualizer: while Essential Voice or another recorder is recording, show a level meter (spike S6 for detection). | Reacts during a recording; idle otherwise. | ✅ `status/VoiceMeter.kt` (level bars while any app records). |
| E6 | Volume indicator (custom, styled): on any volume change (media, ring, notification, alarm, call) show the level for about 1.5 s. Styles: Bar, Ring, Number (shared with E4), brightness, stream icon or label. The user disables the built-in indicator in Settings > Glyph Interface; the app explains how. Detection via spike S10. | Shows on every volume key press within 300 ms; hides after 1.5 s; style change applies immediately. | ✅ `status/VolumeIndicator.kt` (`VOLUME_CHANGED_ACTION` receiver), styles shared with `tools/downloads/Downloads.kt`, deep link to sound settings in `ui/ToolDetailScreen.kt`. |

### F. Home screen widgets

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| F1 | Glyph widget: shows any glyph; options Colours, Invert, Background, Resizable. | Renders on the Nothing launcher; updates on settings change. | ✅ `widget/GlyphWidget.kt`, `widget/GlyphWidgetConfigure.kt` (design, invert, black/white background), `res/xml/glyph_widget.xml` (resizable), `res/layout/widget_glyph.xml`. |
| F2 | AOD Gallery widget: shows the current AOD design with name and index; previous and next switch designs. | In sync with B3. | ✅ `widget/AodGalleryWidget.kt`, `res/xml/aod_gallery_widget.xml`, `res/layout/widget_aod_gallery.xml`. |

### G. Custom glyphs

| ID | Requirement | Acceptance | Status / implemented in |
|---|---|---|---|
| G1 | Import PNG as a custom glyph: usable for triggers (D3), widgets (F1), single-frame AOD design. | Import from Files works; invalid image shows an error. | ✅ `import/PngImport.kt` (centre-crop, scale, 50% threshold, round clip; error toast on failure), import + manage UI in `ui/SettingsScreen.kt`, gallery custom section. |

## 7. Non-functional requirements

| ID | Requirement | Status / implemented in |
|---|---|---|
| N1 | Open source: MIT, public repo `github.com/Jero009/open-glyph`, signed release APKs on GitHub Releases, one-command build. No proprietary Nothing assets. SDK AAR vendored at `app/libs` under the Nothing Developer Programme licence (redistribution terms, S8). | ✅ `LICENSE` (MIT), signing in `app/build.gradle.kts` (`keystore/keystore.properties`, gitignored), build in README. *Deviation:* the SDK AAR is **not committed/vendored** — `scripts/fetch-sdk.sh` downloads and sha256-verifies it into gitignored `app/libs/` (licence-safe; decision Q8). |
| N2 | Privacy: no INTERNET permission at all; no analytics; mic or audio capture only while the visualizer is enabled; nothing stored or sent. | ✅ `app/src/main/AndroidManifest.xml` (no INTERNET permission), capture only while `tools/visualizer/VisualizerService.kt` runs. |
| N3 | Performance: in-app toys 15 fps minimum (games 20+ if S2 allows); app-mode hold refreshes at most every 2 s (Pomodoro background 30 s); zero CPU when idle. | ✅ 15 fps loop `games/GameScreen.kt` (S2: smooth up to 30), hold refresh in `status/StatusTools.kt`, 30 s Pomodoro refresh in `tools/pomodoro/PomodoroService.kt`, AOD redraws only per minute. |
| N4 | Battery: no wake locks except while a game is running; AOD redraws only on `EVENT_AOD`; listeners off when disabled. | ✅ `aod/AodGalleryToyService.kt`, `status/TriggerService.kt` (stops fully when disabled). *Better than spec:* no wake locks at all (games run only while the screen is on). |
| N5 | Compatibility: Android 14+ (API 34). Phone (4a) Pro: full feature set at 13x13. Phone (3): TODO after 1.0. Any other device: gallery and simulator only. | ✅ `app/build.gradle.kts` (minSdk 34), device detection `matrix/MatrixController.kt`, gallery/simulator on any device `ui/MainActivity.kt`. |
| N6 | Robustness: works as gallery and simulator on non-Nothing devices and emulators; survives the Glyph service disconnecting. | ✅ `matrix/MatrixController.kt` (SDK calls guarded, reconnect on service death), on-screen previews never touch the SDK. |
| N7 | UI: Nothing OS styling from `github.com/Jero009/nothing-os-design` (tokens: active states invert, signal red `#D71921` only for alarms, monochrome, OFL fonts Geist, Geist Mono, Doto stand-ins; no gradients), dark default, EN and SL strings, content descriptions. Launcher screens mocked with Stitch before implementation. | ✅ `ui/Theme.kt`, `res/values/colors.xml`, `res/font/{geist,geist_mono,doto}_variable.ttf` (OFL, `THIRD_PARTY_FONTS.md`), dark default, EN strings in `res/values/strings*.xml`. *Deviations:* SL strings dropped (decision Q8); content descriptions still outstanding (a11y follow-up); Stitch mockups were a design-phase artefact, not in the repo. |
| N8 | Code: Kotlin, single Gradle module, no DI framework, no network libraries. Frame generators are pure functions `frame(size: Int): IntArray` authored on a 13-grid first; 25x25 variants are TODO. Unit tests also dump BMP snapshots for visual review. | ✅ Kotlin, single `app` module (`settings.gradle.kts`), `matrix/Matrix.kt` + `designs/Design.kt` pure `render(size, t)`, 23 JVM test files incl. PPM dumps to `build/reports/frames/` (`app/src/test/.../PreviewGen.kt`). *Deviation:* dumps are PPM, not BMP. |

## 8. Spikes (validate on the 4a Pro before the plan is final)

All spikes validated on hardware 2026-12-15 — results and consequences in **`docs/spikes.md`** (S1, S2, S9, S11, F1, F2).

| ID | Question |
|---|---|
| S1 | Does `setAppMatrixFrame` work from a foreground service while another app is in the foreground, and when does the 4a Pro show app-mode content (screen on, face down, AOD)? Needed by D, E, C2. |
| S2 | Max sustainable frame rate via `setAppMatrixFrame(int[169])` in-app and the battery cost at 20 fps. Needed by C3, E1. |
| S3 | Audio capture route: AudioPlaybackCapture consent flow vs mic loopback; which apps are capturable. |
| S4 | Download progress from Play Store and Chrome notifications via NotificationListenerService. |
| S5 | Battery current and voltage semantics on the 4a Pro: sign, unit, update rate. |
| S6 | How to detect an Essential Voice recording. |
| S8 | SDK AAR redistribution licence (LICENSE.md in the kit). |
| S9 | Install path to the phone: USB adb or wireless debugging. |
| S10 | Volume change detection: does the hidden `android.media.VOLUME_CHANGED_ACTION` broadcast reach a context-registered receiver in a foreground service on the 4a Pro's Android 17 build? Alternative if not. |
| S11 | AOD toy on the 4a Pro: `EVENT_AOD` cadence, whether the Toys Manager deep link exists, and how an AOD toy coexists with app-mode content. |
| TODO | S7 (Phone 3): which input reaches a toy on a quick press. Deferred with Phone (3). |

## 9. Delivery order (all 4a Pro features are in scope; this is only the order)

| Version | Content |
|---|---|
| v0.1 | Skeleton, 13x13 frame engine, AOD clock toy, app mode from a foreground service, fps test (closes S1, S2, S11). ✅ |
| v0.2 | Launcher (A), AOD Gallery designs (B), triggers (D), volume indicator (E6), battery and wattage (E3). ✅ |
| v0.3 | Pomodoro (C2), call status (E2), music visualizer (E1), download progress (E4). ✅ |
| v0.4 | Arcade (C3), Flip a Coin (C1), voice visualizer (E5), widgets (F), custom import (G). ✅ |
| v1.0 | Polish, signed release, README with screenshots. ✅ (`feature/polish`, versionName 1.0.0; Slovenian dropped per Q8; screenshots pending capture on hardware) |
| TODO | Phone (3): 25x25 designs, Glyph Button toys, Toys Manager flow. |

## 10. Decisions (resolved 2026-12-15, plus Q8 2026-12-16)

| ID | Decision |
|---|---|
| Q1 | Delivery order in section 9: approved. |
| Q2 | Name: Open Glyph. |
| Q3 | Licence: MIT. |
| Q4 | Phone (4a) Pro is the primary target; Phone (3) is TODO after 1.0. |
| Q5 | Glyph Toybox is not installed; feature list taken from the Play listing and screenshots. |
| Q6 | Extra feature: custom styled volume indicator (E6). |
| Q7 | Styling source: `github.com/Jero009/nothing-os-design` plus Stitch mockups (N7). |
| Q8 | (2026-12-16) No Slovenian translations — English-only UI, `values-sl` removed. SDK AAR never committed: fetched and sha256-verified by `scripts/fetch-sdk.sh` (EULA: non-commercial, not redistributable). |

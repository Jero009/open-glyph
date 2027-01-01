# Open Glyph Feature Specification

Open Glyph v2.16.0 (main, 2e7863c) is a Glyph Matrix tool and toy app for the Nothing Phone (4a) Pro, package `com.jero009.openglyph`. It renders 13x13 frames on the rear Glyph Matrix through Nothing's Glyph SDK, either as a system AOD toy (when no tools run) or from one foreground service (app mode) when any tool is enabled.

All user settings live in the `open_glyph` SharedPreferences file unless noted otherwise. Widget instances keep their options in a separate `glyph_widget` prefs file.

# Navigation structure

- Home: header with settings pill, a phone hero rendering the current AOD design, and three panels: AOD, Tools (subtitle shows enabled tools out of 10), Toys (7 games).
- AOD page (GalleryScreen): draw new, import glyph, volume step packs link, design gallery with search and sort, LIVE DESIGNS category, presets section, widgets note, local-only footer.
- Tools page (ToolsScreen): 2-column grid of the 10 tool tiles plus VOLUME PACKS and CHARGING PACKS banners. A tile opens the tool detail page where the enable switch lives.
- Toys page: 7 game tiles.
- Settings page: AOD glyph, AOD battery floor, volume tool link, pomodoro tool link, night schedule, automation, restart reliability card, custom glyphs, Shizuku card, backup, diagnostics, about.

# Tools (the 10 registry entries)

Order of `Tools.all` = `StatusTools` then `MediaTools`. Each tool detail page has an ENABLED switch stored under `tool_<id>` (default off). Enabling any tool keeps the shared TriggerService foreground service alive (`anyToolEnabled`). Tools with permissions request them on first enable: triggers needs READ_PHONE_STATE (the in-call trigger row).

## Triggers (tool_triggers)

Glyph flashes or holds when phone system state changes. Per-trigger rows: torch, DND, ringer, Wi-Fi, Bluetooth, hotspot, airplane, mobile data, battery low, alarm, charging, unlock, lock, camera, incall.

Controls (per trigger, Tools > Triggers > expand a row):

- Mode (segmented FLASH | HOLD), key `trigger_mode_<id>`, default FLASH. Hidden for torch (torch always holds while the flashlight is on, dispatch forced to HOLD semantics).
- Charging trigger gets three modes instead: FLASH (one flash per plug-in), HOLD (re-holds), UNTIL UNPLUG (holds until cable out). Key `trigger_mode_charging`, default FLASH. Battery-change churn while charging never re-triggers.
- Charging ring (switch, default off, `charging_ring`): composites a battery ring at brightness 120 around the AOD design while charging; only dots the design leaves at brightness 32 or lower can carry the ring.
- Icon (picker row, key `icon:<id>`, default `auto`): the built-in icon or any saved custom glyph; multi-frame glyphs animate for the 1500 ms flash window and while held.
- Invert (switch, default off, `trigger_invert_<id>`): inverts the icon frame.

Trigger semantics: first sample after a restart seeds (an already-on trigger holds without flashing); rising edge flashes 1500 ms or holds per mode; falling edge clears the hold. Lock and shake are momentary (play once per event, never re-armed by the tick loop); shake is owned by the Battery tool's ChargeShake, not the trigger list.

## Battery (tool_battery)

Charging pack playback and shake-to-show battery glyph.

Three battery thresholds exist by design: (1) Triggers › battery-low, a 1.5 s flash when crossing a 5 % bucket at or below 15 % while charging (BatteryTool); (2) the Beat rule `wp:b9_low_battery`, a user-configured Beat rule trigger; (3) `aod_battery_floor`, the global AOD render floor (Settings). They are independent.

- Wattage readout (switch, default on, `battery_wattage`): live watts/mA hold while charging.
- Plug-in flash (switch, default on, `battery_plug_flash`): on plug-in the charging pack plays (or the plain percent flashes); off means the pack answers the shake only. One owner renders the cable-in moment (pure `plugInOwner`): when the Triggers tool is on, the Triggers › charging row owns it (mode + icon + invert) and this flash stays silent; this flash fires only when Triggers is off. That precedence is printed on the switch itself: "Fires when the Triggers tool is off; the Triggers › charging row owns the plug-in moment otherwise."
- Charging packs link row: opens the CHARGING PACKS page.
- Shake to show: while the Battery tool is enabled, a shake (face-down only, gravity z below -6 and |gx|,|gy| below 4) flashes the active pack's glyph for the current battery percent bucket. Sensitivity (firm/medium/gentle = per-sample delta thresholds 15/10/7 m/s^2, `shake_sensitivity`, default medium) and vibrate (switch, default off, `shake_vibrate`) live on the CHARGING PACKS page. Animated glyphs play one cycle (at least 4 s, capped at 15 s); static glyphs flash 4 s; an empty bucket falls back to the nearest drawn bucket at or below; a completely empty pack shows the plain percent number. Shakes within 2 s of a volume-key press are rejected (Museum pocket rule); 1500 ms refractory between shakes.

## Volume (tool_volume)

Glyph indicator on every stream volume change.

- Style (segmented BAR | RING | NUM | STEPS, key `volume_style`, default BAR), plus custom styles: each saved custom glyph is a selectable style, stored as `custom:<glyphId>`.
- Packs row: pack chips (tap switches, + creates, x deletes with confirm), registry `volume_packs`, active `volume_active_pack`, default pack "Default". Since v2.16.0 three built-in packs (Hearts, Moon, Flame) seed once on first read, one growing glyph per bucket; they are ordinary editable packs and deleting one is permanent.
- Show for (slider 1..10 s, steps of 1, `volume_seconds`, default 3).
- Volume hold (segmented OFF | 2 s, key `volume_hold_ms`, stored 0 or 2000, default 2000): keeps the indicator 2 s after the last volume event.
- Step icons (row opens a dialog): one row per bucket 0..160 step 10 of the active pack. A row opens the editor at `step:<bucket>`; reset clears. Keys `stepicon_<pack>_<bucket>` (169-dot hex fields).
- Open sound settings shortcut (system sound settings).

Display behaviour: every bucket change queues and the pump walks the queue at 120 ms per glyph so no frame tears; queue cap 13 (the whole range).

## Visualizer (tool_visualizer)

Music visualizer: 8 Goertzel bands at 15 fps.

- Style (segmented BARS | EQ | PULSE | RADIAL | WAVE, key `visualizer_style`, default "bars") plus custom glyphs as dance styles (`custom:<glyphId>`).
- No-mic mode (switch, default on, `music_no_mic`): the run follows the media session synthetically, no RECORD_AUDIO use, no mic indicator. Off: mic capture or media projection (Start button) drives real audio; mic opt-in requests RECORD_AUDIO.
- Beat entry row: opens the full-page Beat screen (see Beat below).
- Playing now readout + app allowlist: All apps (default, clears `music_include_apps`) or a per-app toggle list (detected sessions + known media apps). Key `music_include_apps` (string set, default empty).
- Notification listener shortcut if access is missing.
- Step-aside: while a call is ringing/in-call (scope "calls") or additionally an alert is playing (scope "calls+alerts"), the visualizer hold is suppressed for the window. Keys `vis_step_aside_s` (valid 3/5/8/15 s, default 5) and `vis_step_aside_scope` (default "calls"). Hosted on the Beat screen together with lyrics.

## Downloads (tool_downloads)

Parses download-ish notifications (title/text contains download, install, update, sync, transfer, receiv) for progress and shows it. Style segmented RING | FILL | BAR | NUMBER (key `download_style`, default RING). Completion shows a full ring with a bright centre dot.

## Pomodoro (tool_pomodoro)

Work/break timer that plays end-of-phase sounds and vibrates via a foreground service.

- Work minutes (slider 5..90, steps of 5, `pomodoro_work`, default 25; stored range clamps 1..120).
- Break minutes (slider 1..30, steps of 1, `pomodoro_break`, default 5; stored range 1..60).
- Sound (segmented 1..7, `pomodoro_sound`, default 1) with a preview button.
- Start/Pause and Reset buttons; in-app countdown display.

## Alerts (tool_alerts)

Notification alerts on the matrix.

- Master switch is `tool_alerts`.
- Default-pulse controls (B4a, keys on `open_glyph`): glyph source `alert_glyph_ref` ("" = default pulse), duration mode `alert_duration_mode` (SECONDS | LOOPS | UNTIL_DISMISS | UNTIL_UNLOCK, default SECONDS), `alert_seconds` (1..60, default 5), `alert_loops` (1..30, default 1).
- Stays dark while the phone is in use (switch, default on, `alert_stays_dark_in_use`); stays dark during DND (switch, default on, `alert_stays_dark_dnd`).
- Keep alerts quiet (switch, default off, `alert_keep_quiet`): silences normal notifications; essential alerts are never silenced. One quiet decision combines the user switch OR the Rules engine's transient quiet action (`wp:b3_alerts_quiet`, Rules tool screen): either one silences normal alerts; the two keys are never merged because rule re-evaluation rewrites the rule flag every pass.
- Battery saver (switch, default off, `alert_battery_saver`): play `alert_saver_loops` loops (1..30, default 3) then rest on frame `alert_saver_frame` (0..48, default 0).
- Per-rules list (B4b, key `alert_rule_list`): each rule = name, enabled, essential, source (GLYPH | PRESET | TEXT), glyph/preset/text content, use sender name, match conditions (apps, text contains, sender, essential), duration, speed (0.5..2.0), loop direction (FORWARD | REVERSE | PINGPONG). The first enabled matching rule wins; contact matching uses the system contact picker (READ_CONTACTS on demand).

## Gestures (tool_gestures)

Knock/tilt gestures drive actions while the matrix shows a design (toy active) and the screen is off or the phone face down.

- Master switch `tool_gestures`.
- Sensitivity (segmented firm | medium | gentle, `shake_sensitivity`, default medium; the ONE stored sensitivity, shared with the charging-pack picker and the games player: the gesture pipeline maps it to per-sample delta thresholds 15/10/7, the games player to absolute magnitudes 30/25/20; a legacy `wp:b5_sensitivity` value migrates into it on the first gestures-page visit).
- Vibrate on fire (switch, default off, `wp:b5_vibrate`).
- Arm with screen on (switch, default off, `wp:b5_screen_on`, Museum parity relaxation).
- Debug CSV (switch, default off, `wp:b5_debug_csv`): writes a gesture debug CSV to cacheDir.
- Event bindings: DOUBLE_KNOCK, TRIPLE_KNOCK, TILT, PICKUP, FACE_DOWN, FAINT_KNOCK, each bound to an action via the action picker. Keys `wp:b5_bind_<event>`; all six events DEFAULT TO UNSET ("Not bound": no action, no log) - a fresh install never skips tracks on a pocket pickup. Museum parity (media:next on every event) is an explicit choice: bind media:next per event in the picker; the sheet's "Not bound" entry unbinds.

## Rules (tool_rules)

Condition-based automation: 1..6 AND-ed conditions with actions.

- Master switch `tool_rules`.
- Conditions: time window (minutes-of-day 0..1439, midnight wrap aware, ISO weekdays, empty = every day), screen state (OFF | LOCKED | UNLOCKED), face down, DND on/off, ringer mode (normal/vibrate/silent), battery under/above a percent, charging yes/no, battery saver, headphones connected, Bluetooth audio connected, on Wi-Fi (no SSID), app open (PACKAGE_USAGE_STATS appops grant, requested via a Settings shortcut).
- Actions come from the shared action picker (see Actions). Rules also support preset-frame actions.
- Keep alerts quiet flag (`wp:b3_alerts_quiet`, default off) and a preset frame name slot (`wp:b3_preset_frame`).
- Rule store: JSON lines under `wp:b3_rules`; corrupt lines skipped.

## Text (tool_text)

Scrolling text on the matrix, with template substitution ({sender}, battery percent, time).

- Master switch `wp:b6m2_text_enabled` (default off).
- Text field (key `wp:b6m2_text_text`, default empty) with a character budget against the marquee static cap.
- Font (PIXEL | DOT segmented, key `wp:b6m2_text_font_dot`, default DOT).
- Direction (segmented L->R, R->L, T->B, B->T, key `wp:b6m2_text_dir`, default L; the classic left-scroll uses the SDK marquee animator, the rest use the M1 scroll compositor).
- Speed (slider level 1..5 mapping to 2..10 dots/s, key `wp:b6m2_text_speed`, default 3).

## Beat (hosted inside the Visualizer tool page)

Rule-picked visualizer themes plus on-the-beat animation.

- Beat sync (switch, default off, `wp:b9_sync`): on-the-beat detection via spectral flux over the visualizer bands.
- Pause hold (`wp:b9_pause_hold_ms`, clamped, default value from BeatStore): holds the last theme frame while playback pauses.
- Beat low-battery floor (slider 5..100, key `wp:b9_low_battery`, default 15): stops beat when battery is below the floor. Distinct from the AOD battery floor.
- Rules (up to 30, key `wp:b9_rules`): each rule matches app, artist or album (comma-separated OR values per kind, AND across kinds; specificity album > artist > app; later rules win ties) and picks a theme design.
- Hosts the A5 step-aside window and scope rows and the B8 lyrics rows (lyrics master switch, .lrc folder picker, feed status).

# Lyrics (feature, no Tools tile)

Local lyrics display on the matrix, gated by the master switch (`wp:b8_enabled`, default off). Sources: a local .lrc folder (picker, `wp:b8_lrc_dir`) or a broadcast feed (action `com.jero009.openglyph.action.LYRICS_FEED` with Museum-compatible extras: lines, lyrics, offsetMs, payload, track, type incl. wordTimed, clear). Feed state persists under `wp:b8_feed_*` keys. Word-by-word timing when the track carries word tags, scrolling lines otherwise. While active it takes over the visualizer hold after step-aside passes.

# Actions (shared picker, used by gestures, rules, widgets)

Torch toggle/on/off, DND toggle/on/off, ringer cycle/normal/vibrate/silent, volume up/down, media toggle/next, open app (package), open link (URL), timer (1..3600 s), beat start/stop, set design by name. DND actions need the notification policy access (user-granted).

# Toys (7 games)

All render on the matrix and are controlled by tilt, taps on the in-app mirror and shake (shake threshold 25 m/s^2, 600 ms debounce in the game screen).

- Pong: tilt moves the paddle.
- Labyrinth: tilt rolls the ball through walls.
- Hot Potato: pass and shake.
- Brick: breakout; a custom level can be drawn (see below).
- Asteroid: tilt dodging.
- Reaction Duel: tap the left or right half of the mirror.
- Coin: flip; the idle spin and both faces are customizable with gallery glyph references.

Game customization keys: `coin_idle`, `coin_heads`, `coin_tails` (glyph references "custom:<id>", "" = built-in) and `brick_level` (one saved 169-dot hex frame; lit dots above row 9 in the round window become bricks; "" = built-in rows).

# Editor

Round 13x13 grid editor used for designs, trigger icons, volume step buckets and charge pack slots (the bucket forms are prefilled from the saved drawing or the nearest drawn bucket as a template; COPY & EDIT prefills from a design's frames).

Controls:

- Brush | Eraser segmented; brightness slider 0..255 (default 255); "normalize to full" lifts the brightest dot of every frame to 255 preserving ratios.
- Undo / redo (64-deep snapshots), clear frame, invert frame.
- Frame strip: select, add, delete frames; frame time chip cycles 100/200/500/1000 ms (default 200 ms).
- GIF import (system picker; frames land with the GIF's per-frame durations clamped 20..2000 ms; frame-count cap applies).
- Import panel: video import (frames, threshold slider 1..100 %, default 50, dither on/off segmented, default threshold tone), PNG import (SINGLE frame, centre-cropped with a FIXED 50% threshold - the card's sliders do not apply; the frame is appended and selected), raw import paste (Museum JSON | pixel array | frame list).
- Import frames slider 1..24 (default 12).
- Onion skin panel: switch (default off), frames 1|2|3 (default 2), opacity 10/20/30 % (default 20 %).
- Selection panel: flood-pick by connected shape (CS) or tone (ST); SELECT | MOVE | COPY segmented with D-pad shifts; dropping dots outside warns before applying.
- Playback panel (multi-frame only): LOOP | ONCE | PING-PONG | REVERSE (default LOOP) and preview FPS slider 1..30. The preview fps DERIVES from the doc's own frame durations (average, clamped 1..30, empty doc = 12) and re-derives when durations change; the slider is a scrub-speed control only and is labelled "Preview only" - the saved glyph always plays at each frame's own duration.
- Autosave (switch, default off, key `editor_autosave`): writes the draft document to `editor_autosave_doc`; a restore prompt appears on a fresh editor; turning it off clears the draft.
- STL export: mode RAISED | CUTOUT, base/pixel height/pixel size mm fields (defaults 3.0 / 2.0 / 2.5), sub-millimetre warning.
- Save dialog: DESIGN (into the gallery) or ICON for plain edits; bucket saves go straight to their slot.

# AOD page and gallery

- Draw new (opens the editor), Import glyph (.glyph files and Glyph Museum JSON sniffed by format; merge with collision rename), Step packs link, search field, sort segmented RECENT | NAME | FRAMES | SIZE (preview-only; the store order is untouched).
- Design rows: every built-in design plus saved customs, including the three seasonal designs (frostfall, emberline, bloomwave) which ship ungated since v2.12.3. v2.16.0 removed the Christmas set (Snowman, Tree, Gift, Firework, Candy, Bell) and added Binary (clock: hour and minute as two binary dot rows), Comet, Orbit, Rain, Fireflies and Radar. Custom rows carry an EXPORT pill with two entries: Glyph file (.glyph JSON) and Museum JSON.
- Presets section: 12 local slots (4x3 tile grid), each holding a design plus named effects (B7 effect stack: rotate, invert, tone remap (min/max brightness), mirror, outline, breathe) and speed 1..5. Empty tile assigns, filled tile opens set as always-on / re-assign / clear. The active slot is ring-marked with an ALWAYS-ON tag. Store keys `wp:b10_slots` (sparse JSON, always 12 entries) and `wp:b10_active` (index, -1 = none).
- Live designs: a small LIVE DESIGNS category at the end of the design list (CALENDAR, BATTERY, one row each with a one-tap set-as-always-on and a status line; searching matches them like every row). The clock faces (Classic, Bold, Retro LCD, Binary) are ordinary rows in the main list; live designs never take a preset slot. The old separate presets card is gone.
- Local-only footer: Museum cloud saves are not ported.

# Charging packs page (Tools > CHARGING PACKS)

- PLUGGED IN | ON BATTERY segmented: the ON BATTERY view aims at a separate unplugged pack ("" = same as plugged, key `charge_unplugged_pack`); plug-in flashes and shakes while charging always read the charging pack. The unplugged pack renders ONLY on a shake while on battery; plug-in and shakes-while-charging read the charging pack; a pack is never always-on.
- Pack chips (registry `charge_packs`, active `charge_active_pack`, default "Default"; + creates, x deletes). Since v2.16.0 three built-in packs (Bolt, Heart, Drop) seed once on first read: one static glyph per 10 % bucket, an outline that fills bottom-up with the percent; they are ordinary editable packs and deleting one is permanent.
- Granularity segmented: 10 % steps (11 rows) or every 1 % (101 rows), key `charge_fine`, default off.
- One row per percent bucket: tap opens the editor (template from the nearest assigned bucket), PICK assigns an existing gallery glyph, reset clears. Keys `chargeicon_<pack>_<bucket>` holding "custom:<glyphId>" references. Charge-pack glyphs are hidden from the gallery and other pickers and managed here (the picker's long-press is the only other delete path).
- Shake settings card: sensitivity segmented FIRM | MEDIUM | GENTLE (`shake_sensitivity`, default medium) and shake vibrate switch (`shake_vibrate`, default off).

# Volume packs page (Tools > VOLUME PACKS)

Pack chips (create/switch/delete with confirm) plus the step icon rows 0..160 step 10 of the active pack (tap opens the editor at `step:<bucket>`, reset clears). Same page reachable from the Volume tool via STEP ICONS. The built-in Hearts, Moon and Flame packs arrive seeded (see Volume tool).

# Widgets

- Glyph art widget (fully resizable 1x1..4x4), configured in GlyphWidgetConfigure:
  - Design: any built-in or custom design (per-instance key `<id>_design` in the `glyph_widget` prefs, default follows the app AOD design).
  - Looks: LED colour mode WHITE | BLACK | ACCENT | CUSTOM (custom picks one of five swatches), off-dot style BLACK | DIM | HIDDEN, background alpha stepped 0/64/128/191/255, background colour black/white, corner roundness 4 steps, invert switch, brightness min/max steppers (steps of 5, min 0..max, max min..100).
  - Animation: ALWAYS | ON TAP | NEVER (default ALWAYS); NEVER shows a fixed rest frame (stepper, default 0).
  - Tap action: NEXT DESIGN | SEND ALWAYS-ON | FOLDER | NONE | OPEN APP | OPEN LINK, with a target field for app/link and a folder editor (FolderActivity: pick shortcuts, apps from launchable intents).
  - Rotation (per widget): switch (default off = MODE_OFF), design pack (defaults to all designs when first enabled), mode HOURLY | DAILY | UNLOCK (JobScheduler one-shots at wall-clock boundaries, USER_PRESENT for unlock; rescheduled on time/timezone changes; cancelled on widget removal), next design and next boundary readout. Keys `<id>_wp:b11_pack`, `<id>_wp:b11_mode`, `<id>_wp:b11_pos` in the widget prefs; pack capped at 48 entries.
  - Legacy per-instance keys `<id>_invert`, `<id>_dark` remain for old instances.
- Matrix shelf widget (1x4..4x4): rows of preset chips; a chip tap applies that preset as always-on through the one-tap path; the active chip carries a drawn red ring.

# Settings page

- AOD glyph (row opens the current design's detail; the design picker itself is the AOD page). Key `aod_design`, default "classic". Directly below it: the AOD battery floor card (segmented OFF | 10 | 20 | 30, key `aod_battery_floor`, default 0; below the floor percentage the AOD toy renders nothing) - moved here from the design detail page in v2.12.0 because a global control belongs on the global page.
- Volume row: shortcut to the volume tool. Pomodoro row: shortcut to the pomodoro tool.
- Achievements: removed in v2.12.3 (screen, settings entry, counters and unlock gating). The THREE bonus designs (frostfall, emberline, bloomwave) remain as regular ungated gallery designs. Stored counter keys `wp:b15_<counter>` become invisible orphans the backup tolerates; the `wp:b15_` keys are no longer read or written.
- Night schedule card: switch (`night_schedule`, default off), night design picker (all built-ins plus customs; key `night_design`, default ""), start and end times via a clock dial at 5-minute granularity (keys `night_start` default 22:00, `night_end` default 06:00, both clamped 0..1439). Inside the window the AOD toy renders the night design; start > end wraps over midnight, start == end never matches. Inert until the toggle is on and a night design is picked.
- Automation card: master switch stored as `tool_automation` (default off); tell other apps switch (`wp:b1_tell_apps`, default off; enables outbound ACTION_TRIGGER broadcasts); API key display (`wp:b1_key`, generated once; tap to copy, button or long-press to regenerate); wrong-key attempts counter over a rolling 7-day window (`wp:b1_wrong_keys`); named events list (`wp:b1_events`, lines `name|glyphRef|W|O`, W = while-it-lasts hold, O = one-shot) with an add form (name, glyph dropdown, WHILE | ONCE).
- Restart reliability card: battery-optimization exemption request (re-read on every resume) and a shortcut to the system app page for Nothing's autostart switch.
- Custom glyphs card: MANAGE-ONLY (audit D4): Draw new, and a list of all visible custom glyphs with EDIT and DELETE. Media import lives in the editor import panel; `.glyph`/JSON design files import on the AOD gallery page.
- Shizuku card: connection/permission state, request permission, and the charging-meter pin (see below).
- Backup card: export shares `open-glyph-backup.glyphbackup` (JSON: version 1, glyphs, volume packs with their step hexes and the active flag, allowlisted scalar settings); import parses, previews counts and merges glyphs (collision rename), merges packs by id (fresh installs adopt drawn glyphs), restores the file's active pack when it survives, and overwrites allowlisted settings.
- Diagnostics card: version, service running state, battery restriction state, holds count, the last 30 controller log lines in a selectable container, and a copy-log button.
- About card: version and EULA text.

# Shizuku charging-animation pin

Optional (switch `pin_charging_meter`, default off; explicit user choice). When enabled, the app pins Nothing's own charging animations off through a Shizuku shell, enforced on plug-in and periodically while charging because the OS keeps re-enabling them. Pinned keys: `flip_to_glyph_charging_meter_enabled`, `led_effect_charging_enable`, `led_effect_wlr_charging_enable`, `led_effect_gestures_flip_ebable`, `nt_first_charging`, each written to 0 in the secure, global and system namespaces. `led_effect_enable` is never touched (the system owns and reverts it). Restore writes every key back to 1.

# Background plumbing users experience indirectly

- Boot auto-start: a BootReceiver (BOOT_COMPLETED, LOCKED_BOOT_COMPLETED, QUICKBOOT_POWERON) restarts the TriggerService when any tool is enabled; first-sample seeding means already-on states hold their icons without flashing after a reboot.
- One foreground service: TriggerService owns the Glyph session in app mode while any of the 10 tools is enabled; the render loop composes flash > holds > AOD design. With all tools off the service stops and the AOD toy takes the matrix.
- AOD toy: AodGalleryToyService renders the selected design (re-read per tick, so cadence changes apply live; animated customs at their own per-frame durations, built-ins at 1 fps), honours the night schedule and the battery floor, and yields to the status service.
- Step-aside priority in the visualizer: step-aside > lyrics > beat. A call (or an alert, per scope) suppresses the visualizer hold for the window; lyrics take over only where step-aside passes; beat themes only where both yielded.
- Volume display: every bucket change queues and displays in order at 120 ms dwell (no tearing), 1 s dedupe on extended-scale duplicates; the indicator honours the show-for window and the optional 2 s hold.
- Charging shake rule: battery-or-nothing. The pack plays only while the Battery tool is on, the phone is face down, no volume press happened within 2 s, and the 1500 ms refractory passed; otherwise nothing plays (no percent flash fallback unless the pack is completely empty).
- Brightness: frames are authored 0..255 and scaled x8 once at push time to the hardware maximum of 2047 (12-bit levels), so authored ratios match the panel and a full dot is truly full brightness.
- Session healing: push failures trigger session re-arm attempts, a push dedupe cache, and a forced refresh every 30 s while the AOD design is up to bound any dark-panel time at one cycle.
- Local-only posture: no INTERNET permission, no location; any-Wi-Fi detection uses TRANSPORT_WIFI only. Music detection uses the notification listener; mic capture is opt-in.
- Backup and device transfer: cloud backup is disabled in `data_extraction_rules.xml`; device-to-device transfer carries `open_glyph.xml` (glyphs, packs, settings). User-level backup/restore is the Settings page .glyphbackup flow.
- File formats: `.glyph` = `{"version":1,"type":"design|icon","name":...,"frames":[{"durMs":200,"hex":...}]}` with 2 hex chars per dot; Museum JSON (no "version" field) is auto-sniffed on import and offered as an export format; `.glyphbackup` = `{"version":1,"glyphs":[...],"volumePacks":[{"id","name","active","steps":{bucket:hex}}],"settings":{...}}` with an explicit settings allowlist.
- Automation API: while the service runs, an exported broadcast receiver accepts authenticated commands (key-gated, 7-day wrong-key rate memory); SHOW text renders through the text module; outbound trigger events fire behind the tell-apps switch.

# Settings key table

All keys are in the `open_glyph` prefs unless the "Where" column says `glyph_widget` (per-widget-instance prefs).

| Key | Type | Default | Where exposed |
| --- | --- | --- | --- |
| aod_design | string | "classic" | AOD page rows, shelf widget, art-widget tap |
| night_schedule | bool | false | Settings > Night schedule |
| night_design | string | "" | Settings > Night schedule |
| night_start | int (0..1439) | 1320 | Settings > Night schedule (dial, 5-min steps) |
| night_end | int (0..1439) | 360 | Settings > Night schedule (dial, 5-min steps) |
| aod_battery_floor | int (0..100) | 0 | Settings (AOD battery floor card, moved from the design detail page) |
| tool_<id> (10 ids: triggers, battery, volume, visualizer, downloads, pomodoro, alerts, gestures, rules, text) | bool | false | Each tool detail ENABLED switch; automation card (tool_automation) |
| trigger_mode_<id> | string FLASH/HOLD | FLASH | Tool detail > Triggers per row |
| trigger_mode_charging | string FLASH/HOLD/UNTIL_UNPLUG | FLASH | Tool detail > Triggers > charging |
| charging_ring | bool | false | Tool detail > Triggers > charging |
| icon:<triggerId> | string ("auto" or glyph id) | "auto" | Tool detail > Triggers per row (picker) |
| trigger_invert_<id> | bool | false | Tool detail > Triggers per row |
| volume_style | string (BAR/RING/NUMBER/STEPS or custom:<id>) | BAR | Tool detail > Volume |
| volume_seconds | int (1..10) | 3 | Tool detail > Volume (slider) |
| volume_hold_ms | int (0 or 2000) | 2000 | Tool detail > Volume (segmented) |
| volume_packs | string registry "id|name" lines | "Default" | Volume packs page, Volume tool |
| builtin_packs_v1 | bool | false | One-shot seed flag for the built-in volume and charge packs (never backup-allowlisted) |
| volume_active_pack | string | "Default" | Volume packs chips |
| stepicon_<pack>_<bucket> | hex string (338 chars) | none | Step icons dialog, packs page |
| volume_step_<bucket> | string (legacy glyph id) | "" | Read-only legacy migration |
| charge_packs | string registry | "Default" | Charging packs chips |
| charge_active_pack | string | "Default" | Charging packs chips |
| charge_unplugged_pack | string | "" | Charging packs PLUGGED IN / ON BATTERY view |
| chargeicon_<pack>_<bucket> | string ("custom:<id>" or "") | "" | Charging pack bucket rows |
| charge_fine | bool | false | Charging packs granularity segmented |
| battery_wattage | bool | true | Tool detail > Battery |
| battery_plug_flash | bool | true | Tool detail > Battery |
| pin_charging_meter | bool | false | Settings > Shizuku card |
| shake_sensitivity | string firm/medium/gentle | "medium" | Charging packs > Shake settings (ONE key: charging shake, gestures page, games player; legacy `wp:b5_sensitivity` migrates in) |
| shake_vibrate | bool | false | Charging packs > Shake settings |
| coin_idle / coin_heads / coin_tails | string ("custom:<id>") | "" | Coin game customization |
| brick_level | hex frame string | "" | Brick game customization |
| download_style | string (RING/FILL/BAR/NUMBER) | RING | Tool detail > Downloads |
| visualizer_style | string (bars/eq/pulse/radial/wave or custom:<id>) | "bars" | Tool detail > Visualizer |
| music_include_apps | string set | empty (all apps) | Tool detail > Visualizer |
| music_no_mic | bool | true | Tool detail > Visualizer |
| vis_step_aside_s | int (3/5/8/15) | 5 | Beat screen (step-aside) |
| vis_step_aside_scope | string ("calls"/"calls+alerts") | "calls" | Beat screen (step-aside) |
| pomodoro_work | int (1..120, UI 5..90) | 25 | Tool detail > Pomodoro |
| pomodoro_break | int (1..60, UI 1..30) | 5 | Tool detail > Pomodoro |
| pomodoro_sound | int (1..7) | 1 | Tool detail > Pomodoro |
| onboarding_done | bool | false | First-launch onboarding |
| custom_glyphs | string store (pipe lines) | "" | Editor saves, gallery, settings list |
| editor_autosave | bool | false | Editor safeguard panel |
| editor_autosave_doc | string JSON draft | null | Editor draft restore |
| wp:b1_tell_apps | bool | false | Settings > Automation card |
| wp:b1_key | string | generated | Settings > Automation card |
| wp:b1_wrong_keys | string csv timestamps | "" | Settings > Automation card (count only) |
| wp:b1_events | string store "name|ref|W/O" | "" | Settings > Automation card |
| wp:b3_rules | string JSON lines | "" | Rules tool screen |
| wp:b3_alerts_quiet | bool | false | Rules tool screen |
| wp:b3_preset_frame | string | "" | Rules runtime (not user-edited) |
| alert_rules | string (encoded match rules) | "" | Alerts tool (legacy/default path) |
| alert_glyph_ref | string | "" | Alerts tool |
| alert_duration_mode | string SECONDS/LOOPS/UNTIL_DISMISS/UNTIL_UNLOCK | SECONDS | Alerts tool |
| alert_seconds | int (1..60) | 5 | Alerts tool (slider in seconds mode) |
| alert_loops | int (1..30) | 1 | Alerts tool (loops mode) |
| alert_stays_dark_in_use | bool | true | Alerts tool |
| alert_stays_dark_dnd | bool | true | Alerts tool |
| alert_keep_quiet | bool | false | Alerts tool |
| alert_battery_saver | bool | false | Alerts tool |
| alert_saver_loops | int (1..30) | 3 | Alerts tool |
| alert_saver_frame | int (0..48) | 0 | Alerts tool |
| alert_rule_list | string ("|"-separated rule lines) | "" | Alerts tool rule editor |
| wp:b5_sensitivity | string firm/medium/gentle | (legacy) | REMOVED: one-time migration into `shake_sensitivity` at the first gestures-page visit |
| wp:b5_vibrate | bool | false | Gestures tool screen |
| wp:b5_screen_on | bool | false | Gestures tool screen |
| wp:b5_debug_csv | bool | false | Gestures tool screen |
| wp:b5_bind_<event> | string action | default (media:next) | Gestures bindings |
| wp:b6m2_text_text | string | "" | Text tool screen |
| wp:b6m2_text_font_dot | bool (true = DOT) | true | Text tool screen |
| wp:b6m2_text_dir | ScrollDir name (L/R/U/D) | "L" | Text tool screen |
| wp:b6m2_text_speed | int (1..5) | 3 | Text tool screen |
| wp:b6m2_text_enabled | bool | false | Text tool master switch |
| wp:b8_enabled | bool | false | Beat screen lyrics rows |
| wp:b8_lrc_dir | string path | "" | Beat screen lyrics rows (picker) |
| wp:b8_feed_lrc / _track / _at_ms / _offset_ms / _word_timed / _sender | mixed | empty/-1/0 | Internal feed state (not user-edited) |
| wp:b9_rules | string (rule lines) | "" | Beat screen rule editor |
| wp:b9_pause_hold_ms | long (clamped) | default hold | Beat screen |
| wp:b9_low_battery | int (5..100) | 15 | Beat screen slider |
| wp:b9_sync | bool | false | Beat screen switch |
| wp:b10_slots | sparse JSON, 12 entries | all null | Gallery > Presets |
| wp:b10_active | int (-1..11) | -1 | Gallery > Presets |
| <id>_design | string | follows aod_design | Widget configure (glyph_widget prefs) |
| <id>_invert | bool | false | Widget configure (legacy) |
| <id>_dark | bool | true | Widget configure (legacy) |
| <id>_wp:b11_mode | string off/hourly/daily/unlock | "off" | Widget configure rotation |
| <id>_wp:b11_pack | JSON array of design ids | "" | Widget configure rotation |
| <id>_wp:b11_pos | int | 0 | Internal rotation position |

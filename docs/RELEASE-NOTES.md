# Open Glyph v2.16.0 (versionCode 115) - release notes

New always-on designs, and the pack pages finally come with content. The gallery gains six designs: Binary shows the hour and the minute as two rows of binary dots, Comet sweeps a bright head with a fading tail across the window, Orbit circles a dim centre, Rain drops fall onto a faint ground line, Fireflies twinkle out of phase, and Radar sweeps a beam around the centre. The Christmas set (Snowman, Tree, Gift, Firework, Candy, Bell) is deleted; it was December art and it is January. If one of them was your always-on design the app fell back to Classic, pick a new one. The winter Snowflake, Frostfall, Emberline and Bloomwave stay.

The VOLUME PACKS and CHARGING PACKS pages now ship with ready-made packs so you do not have to draw seventeen glyphs yourself. Volume gets Hearts, Moon and Flame: one glyph per level that grows with the volume. Charging gets Bolt, Heart and Drop: the shape draws dim and fills bottom-up with the battery percent. They appear once on first launch after the update, sit in the normal pack chips, and behave exactly like packs you drew yourself: switch, edit a slot, delete. Deleting one is permanent, it never comes back, and a backup restore onto a fresh install gets them again. Version 115.

---

# Open Glyph v2.15.2 (versionCode 114) - release notes

Haptic feedback everywhere. Every tap now gives a short tick: buttons, list rows, switches, the segmented mode pills, chips, the home cards, gallery rows, pack pills, and the editor's tool tabs, undo and redo, play and add frame. Drawing on the canvas ticks lightly per dot as it flips under your finger, only when the dot actually changes, so a stroke feels like a ratchet and holding still is silent. The ticks go through the system touch feedback path, so they respect your vibration and haptics setting and no-ops on devices without a vibrator.

The vibration options that already existed now actually vibrate. The pomodoro phase-end buzz, the gesture-fired buzz, and the shake vibrate option called the Vibrator directly, but the app never declared the VIBRATE permission, so those calls silently failed every time. The permission is now in the manifest, granted at install, and those three features fire for real. This also clears the vibration permission warnings from lint. Version 114.

---

Editor fix: drawing new glyphs works again. Since the selection upgrade, the editor silently started in SELECT mode, so every tap on the canvas flood-picked a selection instead of painting and a fresh empty canvas lit up all red with selection rings, which looked like drawing was broken. The canvas now starts in paint mode, a tap or drag paints the brush stroke again, and the eraser erases. The selection tools still live in the ACTIONS tab, where the mode row gained an explicit PAINT pill; SELECT flood-picks as before, and the move and copy arrows appear only while MOVE or COPY is armed. Switching to BRUSH or ERASER always returns to painting. Nothing stored changed, so existing glyphs keep their frames and timings.

Volume follow-up: the 2.15.0 fast-tick poll had a priming bug of its own. It only remembered the last level when it actually showed a change, so on the very first press after opening nothing was remembered, the change never registered, and a press with the app closed still stayed silent. Every sample now primes the memory, show or not; verified on the emulator, the poll shows the new level on the first backgrounded press within one tick. Version 113.

---

Volume speed fix: with the app closed, a volume press only updated the glyph after about half a second. Measured on the phone, the cause is the system holding the volume broadcast back from backgrounded apps (AudioService 13.341, delivery 13.852), so the volume tool now samples the music volume directly on the fast render tick: with this tool enabled the render loop stays on its 100 ms cadence and a press shows within one tick no matter which app is open. The delayed broadcast still arrives and now lands on the already-shown level, where it resets the hold exactly like before, so hold timing and the walk are unchanged. Ringer and alarm volume keep using the broadcast path. Battery note: with the volume tool enabled the render loop no longer idles at one tick per second, which costs a little while a static design is up. Version 112.

---

# Open Glyph v2.14.0 (versionCode 111) - release notes

Bug fix: leaving a game open in the background no longer freezes the glyph. The game kept its matrix hold registered after you pressed HOME or the screen turned off, and a registered hold blocks the AOD design, so the panel kept showing the frozen last game frame until you reopened and exited the game. The hold is now released the moment the game screen hides and retaken when it comes back; pausing inside the game still shows the frame as before. Diagnostics gain one line per release of the hold. Nothing else changed; stored settings keys are unchanged. Version 111.

---

# Open Glyph v2.13.1 (versionCode 110) - release notes

Follow-up to the redesign: the AOD gallery page now matches its mockup fully. The search field is a filled dark pill with a small magnifier glyph instead of an outlined field, and the leftover helper sentences are gone: the draw-and-packs note above the search, the sorting note above the sort row, the presets intro line, the widgets note card, and the local-only footer. Nothing else changed; stored settings keys are unchanged. Version 110.

---

# Open Glyph v2.12.2 (versionCode 107) - release notes

Crash fix: tapping "Alert rules" on the Alerts tool page crashed the app (the same nested-scroll bug class already fixed for the rules and gestures screens in 2.11.1, missed in the alerts overlays). The Alert rules list and the rule editor no longer carry their own vertical scroll, so they scroll with the tool page instead of crashing. Nothing else changed.

---

# Open Glyph v2.12.1 (versionCode 106) - release notes

One UI change: the LIVE DESIGNS presets card is gone. Calendar and Battery now sit in a small LIVE DESIGNS category at the end of the AOD design list (one-tap set as always-on kept, search matches them like every row); the clock faces were already ordinary list rows. The presets section keeps only the 12 slots. Nothing else changed; data, keys and always-on behaviour are untouched.

---

# Open Glyph v2.12.0 (versionCode 105) - release notes

## Removed (with migration notes)

- **Calls tool** removed. The Triggers `incall` row is the one in-call surface (strictly more capable: mode + icon + invert). Migration: none; the row works as before, and the old `tool_calls` switch simply reads false.
- **Voice tool** removed. It duplicated the OS mic-in-use privacy indicator. Migration: none.
- **AOD gallery widget** removed (home-screen instances of the old widget vanish on update). Design switching keeps three surfaces: presets slots, the Matrix shelf widget, and the art-widget tap. Migration: re-add the Matrix shelf widget if you used the gallery widget for switching.
- **Emoji import** removed (it produced mush at 13x13). Media import stays in the editor: Video, PNG, Raw paste. Migration: none.
- **SHAKES and PRESETS_SWITCHED achievement counters** removed (they unlocked nothing). The three bonus designs (FROSTFALL, EMBERLINE, BLOOMWAVE) remain. Migration: none; stored values become invisible orphans the backup tolerates.

## Behaviour changes

- **Gesture bindings default to unset** on fresh installs (was media:next on all six events; a pocket pickup could skip tracks). Museum parity (media:next everywhere) is now an explicit choice: bind media:next per event in the gestures picker; a "Not bound" entry unbinds. Existing installs that never touched a binding move to unset.
- **Plug-in moment has one owner** (pure `plugInOwner`): when the Triggers tool is on, the Triggers charging row owns the cable-in moment and the Battery plug-in flash (pack/percent) stays silent; the pack flash fires only when Triggers is off. The precedence is printed on the battery plug-flash switch.
- **One shake sensitivity** (`shake_sensitivity`) for all three consumers: charging-pack shake and the gestures page map it to per-sample delta thresholds (15/10/7), the games player to absolute magnitudes (30/25/20). The old gestures-only `wp:b5_sensitivity` value migrates into `shake_sensitivity` on the first gestures-page visit (the shared key wins if both were set).
- **Editor preview FPS derives from the frame durations** (average, clamped 1..30; empty doc = 12) and re-derives when durations change; the slider is a scrub-speed control only and is labelled "Preview only. The saved glyph always plays at each frame's own duration."
- **Import consolidation**: media (video, PNG, raw paste) lives only in the editor import panel (PNG is new there: single frame, fixed 50 % threshold); `.glyph`/JSON design files import on the AOD gallery page; the Settings custom-glyphs card is manage-only (draw-new, EDIT, DELETE).
- **AOD battery floor moved to Settings** (was buried on the design detail page). Same key (`aod_battery_floor`), same OFF/10/20/30 values.
- **Alerts quiet precedence**: one decision ORs the user switch (`alert_keep_quiet`) with the Rules engine's transient quiet action (`wp:b3_alerts_quiet`); the two keys are never merged.
- **Alerts legacy rules**: the dead legacy writer was removed; the legacy `alert_rules` read path remains (no automatic conversion; see the spec's Task 13a note).
- **Widget instances** without an options JSON migrate their legacy `<id>_design`/`_invert`/`_dark` keys into the options JSON on the first update (identical render), then the legacy keys are removed.
- **EULA text removed from About** (the OFL font attribution stays).

Volume queue cap: unchanged (13); the owner's on-device stream-max check decides whether the cap sentence changes in a follow-up.

---

# Open Glyph v1.0.0 (versionCode 2) — release notes (draft)

First full release for the Nothing Phone (4a) Pro (Glyph Matrix 13x13, round window).
Signed APK on GitHub Releases; install it directly on the phone (spike S9).

## New since v0.1.0

- **Always on:** one AOD toy ("Open Glyph") with 15 built-in designs — Classic,
  Bold, Retro LCD clocks; Halo, Dive, Rings, Equalizer, Heartbeat, Snowflake
  ambient loops; Snowman, Tree, Gift, Firework, Candy, Bell seasonal set —
  plus imported PNGs. In-app picker with live previews and a 3x1 AOD Gallery
  widget (name, "n of m", previous/next).
- **Status glyphs:** torch, do not disturb, ringer, Wi-Fi, Bluetooth, hotspot,
  airplane mode, mobile data, low battery, alarm, charging — flash or hold
  per trigger, built-in icons or your own glyph, optional invert. One
  foreground service; starts on boot when enabled.
- **Tools:** music visualizer (Bars/EQ/Pulse/Radial/Wave, app audio capture or
  microphone), download progress (Ring/Fill/Bar/Number + done tick),
  battery wattage and current while charging, call status, custom volume
  indicator (Bar/Ring/Number, 1–5 s), voice meter, Pomodoro with seven
  generated CC0 sounds.
- **Games:** Pong, Tilt Labyrinth, Hot Potato, Brick Breaker, Asteroid Dodge,
  Reaction Duel and Flip a Coin — on the matrix, mirrored on the screen.
- **Widgets:** Glyph (2x2, invert, black/white background, resizable) and
  AOD Gallery (3x1).
- **Custom glyphs:** import any PNG; auto-crop, threshold and clip to the
  round 13x13 window; usable as design, trigger icon and widget motif.
- **English UI:** English-only strings in 1.0 (no translations; decision Q8).
- **Nothing OS style UI:** dark theme, Geist/Geist Mono/Doto fonts (OFL),
  onboarding, gallery that works on any Android 14+ device as a simulator.

## Known limitations

- App-mode content (tools, games, triggers) is hidden while an AOD toy or the
  system owns the matrix — Android gives toys priority.
- Phone (3) (25x25 matrix, Glyph Button) is not supported yet.
- The Glyph Matrix SDK is Nothing's proprietary AAR, fetched at build time
  (`scripts/fetch-sdk.sh`); it is not distributed with the app.

MIT licence; not affiliated with Nothing Technology Ltd.

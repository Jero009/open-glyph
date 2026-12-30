# Open Glyph v2.12.0 — Feature-audit fixes Implementation Plan

> **For Hermes:** Use subagent-driven-development skill to implement this plan task-by-task.

**Goal:** Resolve every confirmed finding of the 2026-12-30 feature audit of Open Glyph v2.11.1 (`main @ d8d889e`) — except the Downloads-tool item, which is explicitly out of scope per the owner.

**Architecture:** Single-module Android app (Kotlin, Jetpack Compose), one foreground service (`TriggerService`), settings in the `open_glyph` SharedPreferences. Every decision that can be pure is a pure JVM-tested function; UI files only wire state. The plan keeps that convention: new logic lands as pure functions with JVM tests, deletions are gated by the existing test suite, device-dependent questions get explicit on-device steps for the owner.

**Tech stack:** Kotlin, Compose, Gradle (AGP, JDK 21), SharedPreferences, Nothing Glyph SDK. No new dependencies. **Hard constraint: the app stays local-only — no INTERNET permission, no network calls, ever.**

**Standing restrictions for the executor:**
- No push, no merge, no tag, no version bump outside Task 16 (owner-gated).
- Never add permissions. Never touch `led_effect_enable` in `ShizukuTool` (SystemUI-owned mirror key).
- Do not refactor beyond the tasks: the four rule engines keep their UIs; only the concrete defects (quiet flags, plug-in double-fire) are merged.

---

## 1. Intent

Fix all actionable findings of the accepted feature audit — 9 duplication items, 6 dead-weight items (minus Downloads), and the verifiable load-bearing claims — as v2.12.0, without regressing the local-only posture or the flash > holds > AOD priority chain.

## 2. Audit corrections found during inspection

The audit is directionally right; code inspection corrected these details. The executor follows THIS list, not the audit prose, where they differ:

1. **`wp:b3_alerts_quiet` is not a user switch.** `AlertStore.keepQuiet` (`alert_keep_quiet`) is the only user-facing toggle; `wp:b3_alerts_quiet` is written solely by the Rules engine (`RuleSensors.evaluate`, lines 77/223/253) as a transient rule action state, and it gates *posting* while `keepQuiet` gates *rendering*. A literal "one key" merge would let rule re-evaluation clobber the user's standing choice. Fix shape: ONE decision point (OR), not one key. See Task 1.
2. **Sensitivity thresholds in comments are stale.** `Settings.kt:771` says "30/25/20 m/s^2" but the WP-A1 pipeline uses per-sample DELTA thresholds `FIRM 15 / MEDIUM 10 / GENTLE 7` (`gestures/ShakeDetector.kt:21`). The games' hard-coded `25f` is an absolute-magnitude threshold — a third, incompatible scale. You cannot pass the pipeline threshold to the games' detector (gravity ≈ 9.8 makes it fire constantly). Fix shape: one stored sensitivity, two documented per-consumer mappings. See Task 3.
3. **Widget `<id>_invert`/`<id>_dark` are a live backward-compat layer, not junk** (`GlyphWidget.kt:150-153`: pre-B11 instances without an options JSON). Retirement requires migration first. See Task 13b.
4. **The AOD battery floor UI lives in `DesignDetailScreen.kt:98-113`**, not "Visualizer › Beat" as the audit said. The fix (move to Settings) is the same. See Task 12.
5. **Triggers have no per-row enable switch** — the charging row is active whenever `tool_triggers` is on. The plug-in owner decision is therefore tool-level. See Task 2.
6. **`AlertStore.setRules` (legacy `alert_rules` writer) has zero call sites** — the legacy B4a path is read-only legacy. See Task 13a.
7. **`Games.isShake` has exactly one caller**: `GameScreen.kt:172`. The fix is one-line plus the mapping function.

## 3. Open decisions (defaults chosen — decider may override before execution)

| # | Decision | Default chosen | Why |
|---|---|---|---|
| D1 | Achievements: hide counters vs ship 2 bonus designs | **Delete the SHAKES and PRESETS_SWITCHED counters** (hide, permanently) | YAGNI; shipping 2 new bonus designs is a content project, not a fix. Bonus designs FROSTFALL/EMBERLINE/BLOOMWAVE are untouched. |
| D2 | Quiet flags: OR-merge vs literal single key | **OR-merge at one decision point**, keys documented | See audit correction #1. |
| D3 | Plug-in double-fire precedence | **Triggers › charging row wins** whenever `tool_triggers` is on; the Battery plug-in flash (pack/percent) fires only when triggers are off | The trigger row is the more capable surface (mode + icon + invert). |
| D4 | Import consolidation | **Two hubs by artifact kind:** media → Editor import panel (now incl. PNG); `.glyph`/JSON design files → AOD gallery import (unchanged). Settings card becomes manage-only | A media decoder and a design-file importer are different features; merging them into one screen couples unrelated UX. The flagged redundancy (three media decode surfaces) is gone. |
| D5 | Gesture defaults vs Museum parity | **All six events default to unset (no action)**; Museum parity remains reachable by binding `media:next` manually | The audit's misfire hazard (pocket pickup skipping tracks) outweighs parity; the audit already accepted this trade. |
| D6 | Editor preview FPS: loud label vs derive | **Both:** default fps derives from the doc's own frame durations AND the slider gets a loud preview-only sub-label; the slider stays as a scrub-speed control | Deriving alone removes a genuinely useful control; labeling alone keeps the trap. |
| D7 | Editor speed ×2 duplicate (audit item 8) is D6. | — | — |

---

## 4. Tasks

**Build/verify gate for every task** (repo root `/home/jero/projects/open-glyph`):

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

Expected: `BUILD SUCCESSFUL`. Per-task test filters use `--tests "<fqcn>"`. Commit after every task (`git add … && git commit -m "…"`, conventional prefixes `fix:`/`feat:`/`refactor:`/`docs:` as in `git log`).

### Task 0: Commit the plan itself

**Objective:** Task 1's history starts from a committed plan (the plan file is currently untracked — challenger minor-b).

**Files:** `docs/PLAN-v2.12.0.md` (this file, already on disk).

**Steps:** `git add docs/PLAN-v2.12.0.md && git commit -m "docs: v2.12.0 audit-fixes implementation plan"`. Leave the untracked APKs and `.hermes/` untracked (status quo).

**Verify:** `git log --oneline -1` shows the plan commit; `git status --porcelain` shows no modified tracked files.

### Task 1: Merge the two keep-alerts-quiet flags into one decision point

**Objective:** One visible precedence (user switch OR rule action) for silencing normal alerts.

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/rules/RuleEngine.kt` (next to `suppressNormal`, line ~218)
- Modify: `app/src/main/java/com/jero009/openglyph/alerts/Alerts.kt:92-94, :163-169, :180-188`
- Test: `app/src/test/java/com/jero009/openglyph/rules/RuleEngineTest.kt`
- Modify: `docs/FEATURES.md` (Alerts section — see Task 16 wording)

**Steps:**
1. Write failing test first in `RuleEngineTest`:
```kotlin
@Test fun quietOrCombines() {
    assertEquals(false, Rules.quietOr(false, false))
    assertEquals(true,  Rules.quietOr(true,  false))
    assertEquals(true,  Rules.quietOr(false, true))
    assertEquals(true,  Rules.quietOr(true,  true))
}
```
2. Run: `JAVA_HOME=… ./gradlew :app:testDebugUnitTest --tests "com.jero009.openglyph.rules.RuleEngineTest"` → FAIL (unresolved reference).
3. Implement in `RuleEngine.kt` beside `suppressNormal`:
```kotlin
/** One decision point for "normal alerts are silenced": the user's standing switch
 *  (AlertStore.keepQuiet, `alert_keep_quiet`) OR the Rules engine's transient
 *  KeepAlertsQuiet state (`wp:b3_alerts_quiet`). Never collapse the two keys: rule
 *  re-evaluation writes the rule flag every pass and would clobber the user's choice. */
fun quietOr(userQuiet: Boolean, ruleQuiet: Boolean): Boolean = userQuiet || ruleQuiet
```
4. In `Alerts.kt`, add `private fun quietNow(ctx: Context) = Rules.quietOr(AlertStore.keepQuiet(ctx), RuleStore.alertsQuiet(ctx))` and use it at all three sites: the posting gate (line 92-94, replacing the `RuleStore.alertsQuiet(ctx)` argument), and both `AlertQueue.tick` calls (`quiet =` at 167 and 186, replacing `AlertStore.keepQuiet(ctx)`).
5. Run full gate → PASS. Commit `fix: one quiet decision for alerts (user switch OR rule action)`.

**Verify:** `--tests "com.jero009.openglyph.rules.RuleEngineTest"`, `--tests "com.jero009.openglyph.alerts.*"` green; `grep -n "alertsQuiet\|keepQuiet" app/src/main/java/com/jero009/openglyph/alerts/Alerts.kt` shows only `quietNow` call sites.

### Task 2: One plug-in reaction path (owner decision + visible precedence)

**Objective:** The cable-in moment renders at most one glyph, decided by one pure function.

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/status/Triggers.kt` (near `chargingDispatch`, ~line 297/354)
- Modify: `app/src/main/java/com/jero009/openglyph/status/BatteryTool.kt:49-55`
- Modify: `app/src/main/java/com/jero009/openglyph/ui/ToolDetailScreen.kt:282` (sub-label on the plug-flash switch)
- Test: `app/src/test/java/com/jero009/openglyph/status/ChargingDispatchTest.kt`
- Modify: `app/src/main/res/values/strings_ui.xml` (one sub string), `docs/FEATURES.md`

**Steps:**
1. Failing tests in `ChargingDispatchTest`:
```kotlin
@Test fun plugInOwnerPrecedence() {
    assertEquals(PlugInOwner.TRIGGER_ICON, plugInOwner(triggersOn = true,  plugFlashOn = true))
    assertEquals(PlugInOwner.TRIGGER_ICON, plugInOwner(triggersOn = true,  plugFlashOn = false))
    assertEquals(PlugInOwner.PACK_OR_PERCENT, plugInOwner(triggersOn = false, plugFlashOn = true))
    assertEquals(PlugInOwner.NONE, plugInOwner(triggersOn = false, plugFlashOn = false))
}
```
2. Run filter → FAIL. Implement beside `chargingDispatch` in `Triggers.kt`:
```kotlin
enum class PlugInOwner { TRIGGER_ICON, PACK_OR_PERCENT, NONE }
/** Pure (JVM tested): who renders the cable-in moment. The Triggers charging row wins
 *  whenever the triggers tool is on (audit D3); the battery pack/percent flash is the
 *  fallback. There is NO per-row enable key (audit correction #5). */
fun plugInOwner(triggersOn: Boolean, plugFlashOn: Boolean): PlugInOwner = when {
    triggersOn -> PlugInOwner.TRIGGER_ICON
    plugFlashOn -> PlugInOwner.PACK_OR_PERCENT
    else -> PlugInOwner.NONE
}
```
3. `BatteryTool.kt` line 50: gate the pack/percent branch with `plugInOwner(Settings.toolEnabled(ctx, StatusTools.TRIGGERS), Settings.plugFlashEnabled(ctx)) == PlugInOwner.PACK_OR_PERCENT` (keep the existing `percentFlashAllowed(AppMode.flashBusy())` guard).
4. `Triggers.kt` line 355 `FLASH_ONCE` branch: unchanged in behavior, but now call it *the* owner path — add a one-line comment citing `plugInOwner`; no double fire remains because BatteryTool no longer renders when triggers are on.
5. `ToolDetailScreen.kt:282` battery page plug-flash switch: append sub-label string `battery_plug_flash_sub`: *"Fires when the Triggers tool is off; the Triggers › charging row owns the plug-in moment otherwise."*
6. Full gate → PASS. Commit `fix: single owner for the plug-in moment (triggers row > pack flash)`.

**Verify:** `--tests "com.jero009.openglyph.status.ChargingDispatchTest"` green; manual on-device check (owner): triggers on + battery on + plug cable → exactly ONE glyph renders (the trigger icon); triggers off + battery on → pack glyph/percent once.

### Task 3: One shake sensitivity, three consumers

**Objective:** `shake_sensitivity` is the only stored sensitivity; ChargeShake (per-sample delta), Gestures (per-sample delta) and Games (absolute magnitude) all derive from it.

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/gestures/GestureStore.kt:12-16`
- Modify: `app/src/main/java/com/jero009/openglyph/games/Games.kt:45-47`
- Modify: `app/src/main/java/com/jero009/openglyph/games/GameScreen.kt:172`
- Modify: `app/src/main/java/com/jero009/openglyph/data/Settings.kt:771-773` (comment fix)
- Test: `app/src/test/java/com/jero009/openglyph/gestures/ShakeDetectorTest.kt` (or new `SensitivityMigrationTest.kt`)
- Modify: `docs/FEATURES.md`

**Steps:**
1. Failing tests: `gameShakeThreshold(FIRM)==30f`, `(MEDIUM)==25f`, `(GENTLE)==20f`; migration cases: (a) b5 set + shake absent → shake=b5; (b) BOTH set and different → shake (the shared key) WINS, b5 removed — deterministic, no silent drop either way; (c) both default → no-op.
2. Implement:
   - `Games.kt`, above `isShake`:
```kotlin
/** Absolute-magnitude (m/s^2) shake threshold for the game player, derived from the ONE
 *  stored sensitivity (`shake_sensitivity`). The gesture pipeline uses per-sample DELTA
 *  thresholds (15/10/7, ShakeDetector) — never pass those here (gravity ≈ 9.8). */
fun gameShakeThreshold(s: Sensitivity): Float = when (s) {
    Sensitivity.FIRM -> 30f; Sensitivity.MEDIUM -> 25f; Sensitivity.GENTLE -> 20f
}
```
   - `GameScreen.kt:172`: pass `gameShakeThreshold(Sensitivity.of(Settings.shakeSensitivityRaw(ctx)))` as `threshold` (imports added; `Settings` already importable from games).
   - `GestureStore.kt`: `sensitivityRaw` reads `shake_sensitivity` (default `"medium"`); `setSensitivityRaw` writes `shake_sensitivity`; add `fun migrateSensitivity(ctx)` — case (a): b5 present, shake key absent → copy b5 → `shake_sensitivity`; case (b): both keys present → keep `shake_sensitivity` (canonical), drop b5; always `remove("wp:b5_sensitivity")` when it existed. Call it once from `GestureScreen` composition (or `ServiceHooks` gesture hook start) — pick `GestureScreen` composition start, it's the only writer path.
   - `Settings.kt:771` comment: *"One sensitivity for all three consumers: the WP-A1 pipeline maps it to per-sample delta thresholds (15/10/7, ShakeDetector), the game player to absolute magnitudes (30/25/20, Games.gameShakeThreshold)."*
3. GestureScreen sensitivity Segmented (lines 78-86) keeps working — it now writes the shared key; ChargePackScreen:125 picker unchanged (same key, second entry point — allowed by D-defaults; value is one).
4. Full gate → PASS. Commit `fix: one shake sensitivity across charging, gestures and games`.

**Verify:** `--tests "com.jero009.openglyph.gestures.*"` and games tests green; `grep -rn "b5_sensitivity" app/src/main` → only the migration code; manual on-device: set GENTLE on the Charging page → Gestures page shows GENTLE.

### Task 4: Gesture bindings default to unset

**Objective:** Fresh installs have NO default action on any of the six events (audit ❌5); Museum parity becomes an explicit choice.

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/gestures/GestureEngine.kt:128-132, :278-282`
- Modify: `app/src/main/java/com/jero009/openglyph/gestures/GestureScreen.kt:102-112` (add a "Not bound" option)
- Modify: `app/src/main/res/values/strings_ui.xml` (or gestures strings file) — `gestures_unbound`: *"Not bound"*
- Test: `app/src/test/java/com/jero009/openglyph/gestures/GestureEngineTest.kt`
- Modify: `docs/FEATURES.md` (gestures section)

**Steps:**
1. Failing test: `defaultBinding` returns `""` for every `GestureEvent`; engine skips blank without logging.
2. Implement: `defaultBinding(event) = ""`; in `onGesture` (line 278) insert before parse:
```kotlin
val raw = GestureStore.binding(ctx, ev)
if (raw.isBlank()) return   // unset: no action, no log noise
```
3. GestureScreen picker: prepend a "Not bound" entry that calls `GestureStore.setBinding(ctx, ev, null)`; render the current row's label as `gestures_unbound` when `binding(ctx, ev)` is blank.
4. Full gate → PASS (update `GestureEngineTest`/`ActionPickerSpecTest` assertions that expected `media:next`). Commit `fix: gesture events default to unset (was media:next)`.

**Verify:** tests green; `grep -rn "media:next" app/src/main/java/com/jero009/openglyph/gestures/` → no default left; manual on-device: fresh install, pick up phone face-down → no track skip.

### Task 5: Cut the Calls tool (trigger row survives)

**Objective:** One in-call surface: the Triggers › `incall` row.

**Files:**
- Delete: `app/src/main/java/com/jero009/openglyph/status/CallStatus.kt`
- Modify: `app/src/main/java/com/jero009/openglyph/status/StatusTools.kt` (remove CALLS const + registry entry + update object doc comment line 6)
- Modify: `app/src/main/java/com/jero009/openglyph/status/TriggerService.kt` (remove line 141 `CallStatus.tick`, line 182 `CallStatus.start`, line 200 `CallStatus.stop`)
- Modify: `app/src/test/java/com/jero009/openglyph/status/CallVoiceFramesTest.kt` — delete exactly the two Call tests (`ringing_hasFourDistinctFrames_insideTheCircle`, `inCallPulse_hasThreeDistinctFrames`); the file STAYS this task (Task 6 deletes the remaining `voiceMeter_hasFiveBars_andChangesWithTicks` test and then the file)
- Modify: `app/src/main/res/values/strings*.xml` (`tool_calls`, `tool_calls_summary`)
- Modify: `docs/FEATURES.md`

**Steps:** remove in the order above; the `incall` trigger path (`Triggers.kt:220-228` receiver + A3 dispatch + `TriggerIcons` "incall" icon) is UNTOUCHED. `READ_PHONE_STATE` stays (triggers still declare it). Grep `CallStatus` → zero hits. Full gate → PASS. Commit `refactor: remove the Calls tool (Triggers incall row is the one surface)`.

**Verify:** `grep -rn "CallStatus\|tool_calls" app/src` → only FEATURES.md history (if any); tools registry renders 10 tiles.

### Task 6: Cut the Voice tool

**Objective:** Remove the weakest tool (audit ❌3).

**Files:**
- Delete: `app/src/main/java/com/jero009/openglyph/status/VoiceMeter.kt`, `app/src/test/java/com/jero009/openglyph/status/CallVoiceFramesTest.kt`
- Modify: `StatusTools.kt` (VOICE const + entry), `TriggerService.kt` (`voiceLoop` at 145-147 and its `handler.post(voiceLoop)` at 178)
- Modify: strings (`tool_voice*`), `docs/FEATURES.md`

**Steps:** same pattern as Task 5. `RECORD_AUDIO` permission STAYS (the visualizer mic mode uses it — `wp:media` manifest block). Grep `VoiceMeter` → zero hits. Commit `refactor: remove the Voice tool`.

**Verify:** full gate PASS; Tools grid shows 10 tools; `grep -rn "VoiceMeter\|tool_voice" app/src` → zero.

### Task 7: Cut the AOD gallery widget (strongest widget cut)

**Objective:** Design switching has exactly three surfaces: presets slots, Matrix shelf widget, art-widget tap.

**Files:**
- Delete: `app/src/main/java/com/jero009/openglyph/widget/AodGalleryWidget.kt`, `app/src/main/res/xml/aod_gallery_widget.xml`, `app/src/main/res/layout/widget_aod_gallery.xml` (the layout's only user is the deleted class, `AodGalleryWidget.kt:39`; it is also named at `aod_gallery_widget.xml:10`)
- Modify: `app/src/main/AndroidManifest.xml:108-115` (remove the receiver block)
- Modify: `app/src/main/java/com/jero009/openglyph/actions/ActionExecutor.kt:21, :90` (remove import + update call)
- Modify: `app/src/main/java/com/jero009/openglyph/ui/DesignDetailScreen.kt:46, :78` (remove import + update call)
- Modify: `docs/FEATURES.md` (no `aod_gallery_*` strings exist in `res/values` — verified; nothing to remove there)

**Steps:** delete, de-reference. **SPARE the toy service's assets:** `res/drawable/aod_gallery_preview.xml` and `AndroidManifest.xml:103` (`com.nothing.glyph.toy.image`) belong to `AodGalleryToyService`, NOT the widget — deleting them breaks the AOD toy (AAPT/manifest failure). `MatrixShelfWidget`, `GlyphWidget` tap actions and presets slots untouched. Full gate → PASS. Commit `refactor: remove the AOD gallery widget (3 design-switch surfaces remain)`.

**Verify:** `./gradlew :app:assembleDebug` green; `grep -rn "AodGalleryWidget" app/src` → zero; the remaining `aod_gallery` hits in `res/` + `AndroidManifest.xml` are EXACTLY the toy drawable and manifest line 103; manual on-device: existing home-screen instances of the old widget simply vanish (expected, note in release notes).

### Task 8: Delete the dead achievement counters

**Objective:** No counter visible to users tracks toward nothing (audit ❌1, D1).

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/achievements/Achievements.kt` (remove `SHAKES`, `PRESETS_SWITCHED` enum entries lines 14/16; fix comments lines 6-7, 27)
- Modify: `app/src/main/java/com/jero009/openglyph/status/ChargeShake.kt:205-209` (remove record block)
- Modify: `app/src/main/java/com/jero009/openglyph/presets/Presets.kt:164-167` (remove record block)
- Modify: `app/src/main/java/com/jero009/openglyph/achievements/AchievementScreen.kt:124-130` (remove two `when` branches)
- Modify: `app/src/main/res/values/strings_achievements.xml` (remove `ach_counter_shakes`, `ach_counter_presets`)
- Test: `app/src/test/java/com/jero009/openglyph/achievements/AchievementsTest.kt` (rewrite SHAKES/PRESETS_SWITCHED usages to `SHOW_MINUTES`/`DESIGNS_CREATED`)

**Steps:** TDD not applicable (pure deletion); run the achievements test filter first to see the expected failures, edit, re-run. Stored counter keys `counter_shakes`/`counter_presets` (check exact key format in `AchievementStore.key`) become orphans — leave them, they are invisible and the backup format tolerates extra keys (verify with `GlyphBackupTest` green). FROSTFALL/EMBERLINE/BLOOMWAVE unlock logic untouched (`lockedBonusIds` never referenced the removed counters). Commit `refactor: drop SHAKES/PRESETS_SWITCHED counters (unlocked nothing)`.

**Verify:** `--tests "com.jero009.openglyph.achievements.*"` green; achievements screen shows exactly 3 counters + 3 bonus designs.

### Task 9: Cut emoji import

**Objective:** Remove the mush-producing importer (audit ❌2).

**Files:**
- Delete: `app/src/main/java/com/jero009/openglyph/import/EmojiImport.kt`
- Modify: `app/src/main/java/com/jero009/openglyph/ui/EditorScreen.kt` — remove the import (line 80), the `emojiOpen` state (176), the NavRow (391-392), and the AlertDialog (595-617)
- Modify: `app/src/main/res/values/strings_b12.xml` (`b12_import_emoji`, `b12_import_emoji_hint`)
- Modify: `docs/FEATURES.md`

**Steps:** delete + de-reference; `grep -rn "EmojiImport\|import_emoji" app/src` → zero (no EmojiImportTest exists). GIF/video/raw/PNG importers untouched. Full gate → PASS. Commit `refactor: remove emoji import`.

**Verify:** gate green; editor Import card shows Video / Raw (+ PNG after Task 11) only.

### Task 10: Editor preview FPS derives from frame durations + loud label

**Objective:** Kill the "author at 30, ship at 5" trap (audit ⚠️8, D6).

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/ui/EditorScreen.kt:168` (fps init) and `PlaybackPanel` (`:793-805`)
- Test: `app/src/test/java/com/jero009/openglyph/matrix/EditorLogicTest.kt`
- Modify: `app/src/main/res/values/strings_b12.xml` (`b12_fps_preview_only` sub-label), `docs/FEATURES.md`

**Steps:**
1. Failing test (pure fn — put it next to other editor logic, e.g. in `Editor.kt` or the EditorScreen-adjacent logic file where `PlaybackMode` lives):
```kotlin
@Test fun previewFpsDerivesFromDurations() {
    assertEquals(10, previewFpsFor(listOf(100, 100, 100)))      // avg 100 ms -> 10 fps
    assertEquals(30, previewFpsFor(listOf(1, 1)))               // clamped high
    assertEquals(1,  previewFpsFor(listOf(5000)))               // clamped low
    assertEquals(12, previewFpsFor(emptyList()))                // legacy default
}
```
2. Implement:
```kotlin
/** Preview cadence derives from the doc's own per-frame durations (audit D6): the saved
 *  glyph ALWAYS plays at its frame times; the slider is a scrub-speed control only. */
fun previewFpsFor(durationsMs: List<Long>): Int {
    if (durationsMs.isEmpty()) return 12
    val avg = durationsMs.average()
    return (1000.0 / avg).toInt().coerceIn(1, 30)
}
```
   `EditorScreen.kt:168`: `var fps by remember(doc) { mutableIntStateOf(previewFpsFor(doc.frames.map { it.durMs })) }` (match the actual `Frame` duration field name — check `EditorDoc`/`durMs` usage at line 612).
3. `PlaybackPanel`: add the sub-label under the slider — `b12_fps_preview_only`: *"Preview only. The saved glyph always plays at each frame's own duration."*
4. Full gate → PASS. Commit `fix: editor preview fps derives from frame times, labeled preview-only`.

**Verify:** `--tests "com.jero009.openglyph.matrix.EditorLogicTest"` green; manual: open a 5 fps glyph → preview plays at 5 fps without touching the slider.

### Task 11: Import consolidation (D4)

**Objective:** Media import lives only in the Editor import panel; the Settings custom-glyphs card becomes manage-only.

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/ui/EditorScreen.kt` (B12 import card, lines 386-401): add a PNG row + `pngPicker = rememberLauncherForActivityResult(OpenDocument)` with mime `image/*` (launcher mechanics mirror `gifPicker` at 255-263; the DECODE does not). PNG is a SINGLE-frame import with a FIXED 50 % threshold: decode via `PngImport.fromUri(ctx, uri)` → `Frame?` (real signature, verified; `decodeFrame(uri, threshold, dither)` does NOT exist), non-null → append the frame to the doc and select it; the card's threshold/dither sliders do NOT apply to PNG (`fromUri` takes no threshold)
- Modify: `app/src/main/java/com/jero009/openglyph/ui/SettingsScreen.kt:153` (remove the Import PNG `PrimaryButton`) and the now-unused `import` launcher above it
- Modify: strings — add `editor_import_png` ("Import PNG"); remove `settings_import_png` if now unreferenced
- Modify: `docs/FEATURES.md`

**Steps:** wire the picker exactly like `gifPicker` (threshold/dither sliders already shared by the card). Settings card keeps: draw-new, EDIT, DELETE (bulk manage — its unique value per the audit). Gallery `.glyph`/JSON import untouched. Full gate → PASS (PngImportTest is pure and unaffected). Commit `refactor: single media import hub in the editor; settings glyph card manages only`.

**Verify:** gate green; `grep -rn "settings_import_png" app/src` → zero; manual: import a PNG from the editor → frames land in the doc.

### Task 12: AOD battery floor moves to Settings + battery-threshold section rewritten

**Objective:** The global floor gets a global home; the three battery thresholds are documented in one place (audit ⚠️7).

**Files:**
- Modify: `app/src/main/java/com/jero009/openglyph/ui/DesignDetailScreen.kt:98-113` (remove the WP-A8 card)
- Modify: `app/src/main/java/com/jero009/openglyph/ui/SettingsScreen.kt` (add the same `NtCard` — `design_floor_title`/`design_floor_sub` strings, same `Segmented` OFF/10/20/30 writing `Settings.aodBatteryFloor`) near the AOD glyph section
- Modify: `docs/FEATURES.md` (see Task 16 for the exact paragraph)

**Steps:** move the card verbatim (state pattern from `DesignDetailScreen.kt:107` included); do not rename strings (they are generic enough). No logic change: `AodGalleryToyService.kt:89` reads the same key. Full gate → PASS. Commit `fix: AOD battery floor moves to Settings (global control, global page)`.

**Verify:** gate green; manual: floor set to 20 in Settings → below 20 % the AOD toy renders nothing (owner on device).

### Task 13: Retire legacy keys (time-boxed, per audit ❌6)

**Objective:** No second code path for widget options or alert rules; `volume_step_` migration stays as-is (the audit already accepted it).

**13a. Legacy `alert_rules`:**
- Files: `alerts/Alerts.kt:110-111` (legacy branch), `alerts/AlertStore.kt:20-21` (`rules`/`setRules`), `alerts/AlertRuleStore.kt`, new migration in `status/ServiceHooks.kt` (startup hook, pattern already used for feature hooks).
- Steps: (1) Read `AlertRuleStore`'s rule model first. (2) Migration (runs once at service start): if `alert_rule_list` is empty AND `alert_rules` decodes non-empty → create one B4b rule per legacy matcher rule with default job settings (name "Imported rule N", match = the legacy rule, default frames/duration = the legacy path's behavior at `Alerts.kt:111`). Write with `AlertRuleStore.save`. Then delete the legacy branch in `Alerts.kt` and `AlertStore.rules`/`setRules`. (3) **Decision rule:** if the legacy AlertRules → B4b Rule conversion turns out to be non-mechanical (semantic gaps the executor cannot resolve), STOP, keep the read path, delete only the dead `setRules` writer, and note the deviation in the commit message + release notes.
- Test: extend `AlertRuleStoreTest` with the migration roundtrip (legacy blob → decoded list non-empty).

**13b. Widget `<id>_design/_invert/_dark` compat keys:**
- Files: `widget/GlyphWidget.kt:100-160` (`Options` store + legacy readers), `widget/GlyphWidgetConfigure.kt` (already writes options).
- Steps: (1) In `GlyphWidget.update`'s per-id path, before rendering: if `OptionsStore.read(ctx, id) == null` AND any legacy key exists for that id → build Options from `designId/invert/dark` and `OptionsStore.write` it (defaults reproduce the same render — see the byte-for-byte comment at 150-153). (2) After the migration write, `remove("${id}_design"/"_invert"/"_dark")`. (3) Delete the legacy fallback arms in `currentDesignId`/looks resolution.
- Test: extend `WidgetLooksTest`: legacy-key instance → first update migrates → options JSON present, legacy keys gone, render unchanged (compare `MatrixView` input frame before/after).

**Verify (whole task):** full gate green; `grep -rn "alert_rules\"" app/src/main --include=*.kt` → only the migration reader (13a step 2) or nothing; `grep -rn '"\${id}_invert"\|"\${id}_dark"' app/src/main` → only migration code. Commit `refactor: retire legacy alert_rules + widget compat keys via one-time migration`.

### Task 14: Device-dependent verifications (owner runs; no code change by default)

**Objective:** Settle the audit's two unverified claims on the 4a Pro.

**Steps (manual, `adb` from `~/android-platform-tools` or repo tools dir):**
1. **`led_effect_gestures_flip_ebable` spelling** (`ShizukuTool.kt:93`):
   ```bash
   adb shell settings list secure | grep -i flip
   adb shell settings list global  | grep -i flip
   adb shell settings list system  | grep -i flip
   ```
   - If a key spelled `…flip_enable` exists (and `…flip_ebable` does not): change line 93 to the correct spelling, commit `fix: correct the gestures-flip vendor key spelling (verified on device)`.
   - If `…flip_ebable` exists: keep the string, strengthen the comment with the new dump date (the 2026-12-20 dump comment at line 81-83 suggests it may genuinely be Nothing's typo).
2. **Volume queue cap 13 vs 17 step buckets** (`VolumeIndicator.kt:47`):
   ```bash
   adb shell media volume --stream 3 --get
   adb shell cmd media_session volume  # cross-check
   ```
   - Record the stream's max index. If max index ≤ 120 (13 steps of 10): the cap is correct — add one sentence to FEATURES.md volume section ("the queue cap 13 equals the full walkable range on this device; step buckets beyond the stream max never occur"). If max > 120: raise `QUEUE_CAP` to ceil(max/10), commit `fix: volume queue cap matches device stream range`, and update the doc.

**Verify:** paste the dump lines into the PR/commit message; the doc (or code) change follows the decision rule.

### Task 15: Remove the EULA line from About

**Objective:** Drop ceremony text (audit ❌7).

**Files:** `app/src/main/java/com/jero009/openglyph/ui/SettingsScreen.kt:231`, `res/values/strings_ui.xml` (`settings_about_eula`).

**Steps:** delete the `Text` line and the string; grep `eula` (case-insensitive) → zero. Commit `chore: remove EULA text from About`.

**Verify:** `grep -rin eula app/src` → zero; gate green.

### Task 16: Spec + release prep (OWNER-GATED final step)

**Objective:** FEATURES.md tells the truth for v2.12.0; version stamps consistent.

**Files:** `docs/FEATURES.md`, `docs/RELEASE-NOTES.md`, `app/build.gradle.kts:23-24`.

**Steps (doc edits in one pass):**
1. Header: version → `v2.12.0 (main, <HEAD sha at release>)` — the audit's stale-stamp finding; stamp at release time, not before.
2. Tools: 12 → 10 everywhere (navigation subtitle text, registry intro, "Tools with permissions" sentence: READ_PHONE_STATE now only for triggers).
3. Remove/rewrite sections: Calls tool, Voice tool, AOD gallery widget, emoji import, the two achievement counters (note the three bonus designs remain).
4. Add the decided semantics: quiet-flag OR precedence (Task 1); plug-in owner precedence (Task 2, incl. the battery plug-flash sub-label text); one sensitivity + two consumer mappings (Task 3); gestures default unset with Museum parity as explicit choice (Task 4 — note the parity deviation); preview-fps rule (Task 10); import rule (Task 11: media → editor panel, `.glyph`/JSON → AOD page, settings card = manage); AOD floor location (Task 12).
5. Battery thresholds paragraph (one place): *"Three battery thresholds exist by design: (1) Triggers › battery-low — a 1.5 s flash when crossing a 5 % bucket ≤ 15 % while charging (`BatteryTool.kt:35`); (2) Beat rule `wp:b9_low_battery` — a user-configured Beat rule trigger; (3) `aod_battery_floor` — the global AOD render floor (Settings). They are independent."*
6. Charge-pack ON-BATTERY sentence: *"The unplugged pack renders ONLY on a shake while on battery; plug-in and shakes-while-charging read the charging pack; a pack is never always-on."* (This is the audit's "one sentence would fix it" item; behavior verified at `ChargeShake.onShake` + `chargePackIdFor`.)
7. Volume cap sentence per Task 14's finding.
8. `RELEASE-NOTES.md`: v2.12.0 entry listing the removals (Calls tool, Voice tool, gallery widget, emoji import, achievement counters) and behavior changes (gesture defaults, plug-in precedence, sensitivity key merge, preview fps) — removals need migration notes for users.
9. `versionCode = 105`, `versionName = "2.12.0"` **only after the owner approves the release** (standing restriction).

**Verify:** `grep -n "the 12\|out of 12\|(12 ids)\|12 registry" docs/FEATURES.md` → ZERO hits — it must catch exactly the five tool-count lines that say 12 today: line 9 "out of 12", line 11 "the 12 tool tiles", line 15 "the 12 registry entries", line 233 "any of the 12 tools", line 257 "(12 ids)". Presets' "12 local slots" (line 184) and "12 entries" (line 331) must REMAIN 12 — the grep pattern is written so it does not match them. Then `grep -n "Calls tool\|Voice tool\|emoji" docs/FEATURES.md` → no stale claims; README version cross-check; full gate green.

---

## 5. Risks and rollback

| Risk | Mitigation / rollback |
|---|---|
| Plug-in owner change alters behavior existing users rely on (battery pack flash silently stops when triggers are on) | The sub-label (Task 2 step 5) states the precedence on the exact screen where they set it; release notes call it out. Rollback = revert Task 2 commit; it is isolated to 2 files + tests. |
| Sensitivity key migration misfires for users who set the two keys differently | Migration only copies when `shake_sensitivity` is absent and b5 differs from default; worst case a gesture re-tune. Rollback = revert Task 3. |
| Widget options migration loses custom looks | Migration runs before any render and copies the exact legacy values; `WidgetLooksTest` pins render equality. Rollback = revert Task 13b. |
| Legacy `alert_rules` migration imports rules with wrong job settings | Task 13a has an explicit abort-to-fallback decision rule; fallback keeps the read path (status quo) minus the dead writer. |
| Removing tools breaks `anyToolEnabled` keep-alive or boot auto-start | `tool_*` keys of removed tools simply read false; `StatusTools.all` is the single registry source (`Tool.kt:18`). Boot tests (`SweepBootActionsTest`, `Bughunt25VolumeBootHardeningTest`) must stay green — they are the tripwire. |
| `CallVoiceFramesTest` deletion removes real frame coverage | The frames it covered belong to the removed tools; `TriggerIconsTest`/`TriggerIconsAnimateTest` still cover the surviving incall trigger icon. |
| Achievement orphan keys confuse backup/restore | `GlyphBackupTest` + `BughuntBackupRestoreTest` green is the gate; extras keys are tolerated by the backup codec. |
| Compose staleness on the moved floor card (SettingsScreen reads prefs via `remember`) | SettingsScreen already follows the repo's existing pattern; if the card shows stale state after external changes, apply the repo's ON_RESUME tick pattern (android-planning reference) — do not introduce a ViewModel. |

Rollback overall: every task is one commit; `git revert` per task restores v2.11.1 behavior incrementally. No data migrations are destructive except Task 13b/13a key removals — both run after copying values forward.

## 6. Not in this plan

- **Downloads tool fix** (parse notification `progress` extras instead of text-contains) — excluded by the owner.
- **Consolidating the four rule engines into one matching layer** — deferred; Task 1 documents quiet precedence, the two concrete defects are fixed, engine split stays deliberate architecture until the owner says otherwise.
- **One physical sensor listener feeding all consumers** — the pipeline is already shared (`ShakePipeline`); merging the three `SensorManager` registrations is architecture risk with no user-visible gain beyond Task 3.
- **Shipping the two missing bonus designs** (the alternative to D1) — content work, not a fix.
- **Release, tagging, APK distribution, Play/store steps** — owner-only.
- **`volume_step_<bucket>` migration removal** — explicitly accepted by the audit (never-resurrect guard documented).

---

## 7. Appendix A — audit traceability (the source audit lives here now)

The source audit (2026-12-30, delivered to the planner in conversation; it exists nowhere on disk) contained **9 duplication findings, 7 dead-weight findings, and 4 load-bearing claims**. This table is the complete record, so the plan is the single self-contained source for execution. Audit criteria, for reference: (a) does the feature serve the one real surface — a 13×13 matrix on the back of the phone, mostly face-down/screen-off; (b) maintenance cost vs distinct value; (c) does it duplicate something already shipped.

### Duplicated (audit section ⚠️)

| ID | Finding, one line | Disposition |
|---|---|---|
| ⚠️1 | Plug-in reaction exists twice: Triggers › charging (`trigger_mode_charging`) vs Battery › plug-in flash (`battery_plug_flash`), two pages, two code paths on the same cable event | **Task 2** (single owner: triggers row > pack flash) |
| ⚠️2 | In-call glyph twice: dedicated Calls tool vs Triggers › `incall` row (strictly more capable) | **Task 5** (cut tool, keep row) |
| ⚠️3 | "Keep alerts quiet" twice: `alert_keep_quiet` vs `wp:b3_alerts_quiet` | **Task 1** (OR-merge — the audit's literal one-key merge is refuted by `RuleSensors.evaluate` rewriting the rule key every pass; see §2.1) |
| ⚠️4 | Four rule engines (Alerts per-rules, Rules tool, Automation events, Beat rules) each with own parser/matching | **Deliberately NOT consolidated** (see §6; the audit itself allowed "document precedence" as the alternative). Concrete sub-defects fixed: quiet precedence (Task 1), plug-in double-fire (Task 2) |
| ⚠️5 | Three shake/knock detectors with separate sensitivities (`shake_sensitivity`, `wp:b5_sensitivity`, games' hard-coded 25) | **Task 3** (one stored sensitivity; the detector pipeline is already shared — `ShakePipeline`) |
| ⚠️6 | AOD design switching on four surfaces; gallery widget adds almost nothing | **Task 7** (cut gallery widget; presets slots + shelf widget + art-widget tap remain) |
| ⚠️7 | Three battery thresholds; global AOD floor buried in the design-detail page ("Distinct from the AOD battery floor" was the tell) | **Task 12** (floor → Settings) + **Task 16 step 5** (one-paragraph doc enumerating all three) |
| ⚠️8 | Editor speed ×2: per-frame durations saved; preview FPS preview-only — author-at-30/ship-at-5 hazard | **Task 10** |
| ⚠️9 | Three import hubs (AOD page, editor panel, Settings card) | **Task 11** (two hubs by artifact kind per D4; Settings card manage-only) |

### Dead weight (audit section ❌)

| ID | Finding, one line | Disposition |
|---|---|---|
| ❌1 | SHAKES / PRESETS_SWITCHED achievements "unlocks nothing yet" | **Task 8** (D1: delete the counters; the three real bonus designs stay) |
| ❌2 | Emoji import → 169-dot mush, spec's own warning concedes it | **Task 9** (cut) |
| ❌3 | Voice tool duplicates OS mic-in-use privacy indicator | **Task 6** (cut) |
| ❌4 | Downloads tool keyword-sniffing false positives; if kept, parse notification `progress` extras | **EXCLUDED BY OWNER** — user instruction "fixes all these except the download progres" (this conversation). No task; also absent from RELEASE-NOTES step 8 |
| ❌5 | All six gesture events default media:next, incl. PICKUP/FACE_DOWN = pocket misfire | **Task 4** (default unset; Museum parity = explicit bind, deviation documented) |
| ❌6 | Legacy keys: `volume_step_<bucket>` (acceptable, never-resurrect guard), widget `<id>_invert/_dark`, legacy `alert_rules` | **Task 13** (13a alert_rules with abort-to-fallback rule; 13b widget keys via copy-before-delete migration; volume_step untouched) |
| ❌7 | EULA in About = ceremony | **Task 15** |

### Load-bearing / unverified claims (audit section "Unverified")

| ID | Claim | The check that settles it |
|---|---|---|
| Claim 1 | `led_effect_gestures_flip_ebable` — is the misspelling Nothing's real vendor key? | **Task 14.1** (owner-run adb dump; decision rule: swap only if `…flip_enable` exists) |
| Claim 2 | Volume queue cap 13 = "whole range" vs step buckets 0..160/10 = 17 | **Task 14.2** (owner-run adb stream-max probe; doc sentence or cap raise per decision rule) |
| Claim 3 | Charge packs' ON-BATTERY render surface never stated plainly | **Task 16 step 6** (the one sentence; behavior verified at `ChargeShake.onShake` + `chargePackIdFor`) |
| Claim 4 | FEATURES.md header stamp `e84e105` stale (HEAD `d8d889e`) | **Task 16 step 1** (stamp refreshed at release time) |

**Completeness assertion:** the audit's findings map 1:1 onto the table above; the only finding without a task is ❌4, excluded by the owner in the same conversation that delivered the audit. The audit's "what would change my verdict" clause (Museum-parity migration value for Calls/Voice/gallery widget) is a product call the owner already accepted; the D-decisions (§3) record the resulting shapes. If any finding surfaces that is not in this table, the plan is incomplete-scope and must grow before dispatch.

# Open Glyph v2.0.1 — tool fixes + custom volume indicators

## 1. Dead style controls (the BAR/RING/NUMBER pills and friends)

ToolDetailScreen reads settings into plain `val`s, so taps save the setting but never move the
selection. Convert every control card in ToolDetailScreen to `mutableStateOf` state updated in
the onSelect/onValueChange callbacks:

- VisualizerControls: style segmented (bars/eq/pulse/radial/wave)
- VolumeControls: style segmented (bar/ring/number) + "Show for" seconds slider + seconds
  text (also + / - steppers if present)
- DownloadsControls: style segmented (ring/fill/bar/number)
- PomodoroControls: work/break/sound controls (work already has `var work by remember` - make
  sure every control follows the same pattern and the UI reflects the saved value on entry)

Behaviour after fix: tapping a pill moves the selection immediately AND persists; sliders update
their label immediately.

## 2. Airplane mode trigger does not activate

The broadcast path is unreliable on this device. Make the polled path authoritative: in
Triggers.tick() (runs once per second), read `Settings.Global.getInt(resolver,
Settings.Global.AIRPLANE_MODE_ON, 0) != 0` and call set(ctx, "airplane", that). Keep the
broadcast receiver (it makes reactions instant), but the poll guarantees state convergence
within a second.

## 3. Torch trigger stays on while the flashlight is active

The torch path flashes for 1.5 s. Change the torch trigger to HOLD semantics: while the
flashlight is on, the (resolved) torch icon holds; when the flashlight goes off, the hold
clears. Implementation: in Triggers.set(), when id == "torch", dispatch hold-on-change and
clear-on-off regardless of the per-trigger FLASH/HOLD mode setting (the mode picker is hidden
for torch in ToolDetail; see below). Add a regression test for the pure dispatch helper.

ToolDetail triggers card: hide the FLASH/HOLD mode segmented row for the torch trigger only
(it is always a hold now); keep icon picker + invert.

## 4. Custom volume indicators

Let Jernej draw his own volume indicators and use them as styles:

- A custom volume indicator = one saved glyph (from the editor, store as today) used as the
  indicator frame, composited with the level dots exactly like step icons (glyph pixels + the
  style's level dots overlaid, dots win where both lit). Reuse the composite renderer from
  step icons.
- VolumeControls: under the STYLE segmented, a "CUSTOM STYLES" list: every saved custom glyph
  with a preview; tapping one sets the volume style to `custom:<glyphId>` (persisted via
  Settings.setVolumeStyle - the key already stores arbitrary strings) and shows it selected;
  a reset entry returns to bar/ring/number. The selected custom one must appear as the active
  choice in the UI (selected pill or highlighted row).
- VolumeIndicator: when style starts with "custom:", resolve the glyph and render the
  composite; fall back to BAR if the glyph was deleted.
- STYLE segmented gains no new pills (customs live in the list below).

## 5. Tests

- Pure: volume style custom resolution + fallback on deleted glyph; torch dispatch helper
  (hold while on, clear on off); airplane poll mapping (0/1 -> off/on).
- All existing tests stay green.

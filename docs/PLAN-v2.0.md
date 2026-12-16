# Open Glyph v2.0 — the matrix editor

Goal: Jernej can draw his own glyphs on the phone and wire them everywhere - as AOD designs and
as trigger/tool icons, including per-step volume icons.

## 0. Rules (unchanged from v1.0)

Ponytail code, TDD for pure logic, only files you own, shared files append-only inside your
comment block, tests + assembleDebug green before any commit, PPM dumps -> PNG review.
English-only. Follow the Nothing OS tokens in ui/Theme.kt (already in the app).

## 1. Matrix editor screen (ui/EditorScreen.kt)

- Full-screen editor: a big tappable 13x13 dot grid clipped to the circle (reuse MatrixView for
  display but interactive: tap a dot toggles it 0 <-> 255; dots outside `inCircle` are disabled).
- Toolbar: Clear, Invert, Undo (single-level, keep a copy of the last grid), Back.
- Save flow (dialog, same style as the PNG import dialog): name it, then choose what it becomes:
  - Save as DESIGN (appears in Gallery > ALWAYS ON via Designs.customDesigns, selectable as the
    always-on glyph),
  - Save as ICON (appears in the trigger icon pickers and the volume step pickers).
  Data: reuse the existing custom glyph store in Settings (name|bits lines) - both AOD custom
  designs and icons read from it; a glyph can serve as either.
- Editing existing glyphs: Settings > custom glyphs rows get an EDIT button opening the editor
  pre-filled with that glyph (same save flow, overwrites).
- Entry points: Gallery header button "DRAW" next to SETTINGS; Settings custom glyphs card
  button "DRAW NEW"; ToolDetail icon picker row "DRAW NEW"; EditorScreen route "editor" with
  optional prefill (screen key "editor:<glyphId>" or "editor:new").

## 2. Custom icons for every trigger (torch, dnd, ringer, wifi, bluetooth, hotspot, airplane,
data, battery_low, alarm, charging)

- TriggerIcons currently maps ids to built-in frames. Extend Settings with a per-trigger
  `icon:<triggerId>` key storing a custom glyph id; TriggerIcons.resolve checks it first and
  falls back to the built-in.
- ToolDetail (triggers FLASH/HOLD card): the icon picker shows built-in icons PLUS every saved
  custom glyph; picking a custom glyph stores `icon:<id>`. A "built-in" entry resets to default.
- The torch, volume, dnd icons everywhere (flash frames, hold frames) must use the resolved
  icon. Tests: resolve order, reset, flash uses custom.

## 3. Volume step icons

- New: Settings keys `volume_step_<bucket>` (bucket = volume 0..100 in steps of 10, so 11
  buckets) each storing a custom glyph id (or empty = default level bar).
- VolumeIndicator: when the current volume's bucket has a custom glyph, render that glyph
  beside the remaining-level dots (glyph left, level dots right; if the glyph alone is chosen to
  be enough, keep the dots - review on device).
- ToolDetail volume card: below the style picker, a "STEP ICONS" row - tapping opens a compact
  list 0-10; each row opens the editor (or picker) for that bucket, shows the current glyph
  preview, and a reset per row.

## 4. Tests

- Editor logic is pure: grid toggle, invert, circle mask, save round-trip through Settings.
- TriggerIcons.resolve order: custom > built-in > fallback.
- Volume bucket mapping: 0, 5, 10, 15 ... 100 -> correct bucket; missing bucket falls back to
  the level bar.
- All existing tests stay green.

## 5. Out of scope (v2.1+)

- Animation editing (multi-frame glyphs), brightness-per-pixel, sharing glyphs, cloud sync.

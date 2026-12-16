# Open Glyph v2.1 — volume packs + home redesign

## 1. Multiple volume step packs

Jernej draws whole ladders (a glyph per bucket, 0-160 step 10) and wants several sets he can
switch between (e.g. "Numbers", "Shapes", "Minimal").

- Storage: per-pack keys `stepicon_<pack>_<bucket>` (bucket 0..160 step 10, hex frame format).
  Pack registry: Settings key `volume_packs`, lines `id|name` (id = sanitized name, unique).
  Active pack: Settings key `volume_active_pack` = pack id.
- Migration: existing global `stepicon_<bucket>` keys become the pack "Default" on first read
  (pure function + tests). Legacy `volume_step_<bucket>` glyph-id migration keeps working and
  migrates into the ACTIVE pack.
- VolumeIndicator: reads step icons from the ACTIVE pack. STEPS style + nearest-bucket fallback
  unchanged, just pack-scoped.
- UI (VolumeControls):
  - a PACK row: horizontal chips of pack names + active highlighted; tap switches active pack;
    a "+" chip opens a name dialog creating an empty pack and activating it;
  - STEP ICONS picker edits the ACTIVE pack (rows 0..160 step 10);
  - long-press/reset per bucket unchanged; a pack DELETE button (except when it is the only
    pack or the active one - delete only non-active packs) with confirm.
- Tests: pack create/switch/delete round-trip, migration, active pack fallback when deleted
  (auto-switch to first remaining pack).

## 2. Home redesign (Glyph-app style, from Jernej's reference screenshot)

Replace the flat gallery list with a layered home screen. The reference: dark phone illustration
with the glyph matrix as the hero, serif large title, gear top-right, then section headers with
big rounded cards leading to pages.

- Header: large light "Open Glyph" title top-left, gear pill top-right (Settings, unchanged
  route). No DRAW/SETTINGS text buttons in the header; drawing moves into a section.
- Hero: a drawn phone silhouette (Canvas: rounded dark body, camera dot, side button hints like
  the reference) with the LIVE matrix circle rendered inside it - the current always-on design
  animating (use MatrixController.live when a service pushes, else render the selected design
  locally at its own cadence). Tap the hero -> the current design's detail page.
- Main sections (cards with icon + title + one-line subtitle, tap opens the page):
  1. ALWAYS ON - current design name + preview -> design gallery/detail
  2. TOOLS - subtitle listing enabled tools count -> the tools list page
  3. TOYS - games -> games list
  4. CREATE - draw new glyph / step packs -> editor + step icon picker entry
  5. VOLUME PACKS - active pack name + count -> pack manager (section 1 UI lives here)
- Keep every existing route and screen working; this is a home shell change, not a navigation
  rewrite. The old flat list moves under ALWAYS ON (design gallery keeps search + all designs).
- Nothing OS styling: SectionHeader kickers, NtCard big rounded cards, Doto/Geist type per
  Theme.kt.

## 3. Tests

- Pack store round-trip, active pack switching, migration, delete-with-fallback.
- Editor step save still writes the active pack.
- All existing tests stay green.

## 4. Version

versionCode 27, versionName 2.1.0-alpha1. English-only. Nothing outside the worktree; no bash
heredocs. Commit per green group on the branch. Finish gate: tests + assembleDebug green +
PPM/PNG dumps of the home hero and the pack chips converted with PIL.

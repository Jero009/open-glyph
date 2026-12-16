# Open Glyph v2.0.2 — volume step pack + STEPS style

Problem: step icons drawn from the volume tool were saved into the shared custom glyph store,
so they pollute CUSTOM STYLES, ALWAYS ON and trigger pickers, and there is no style that uses
them.

## 1. Step icon pack (separate storage)

- New dedicated store for volume step icons: Settings keys `stepicon_<bucket>` (bucket 0..100
  step 10) storing the BITS directly (the 169-value frame, hex-encoded like the v2.1 animated
  store or base64 - pick one format, pure encode/decode functions + tests). Nothing written to
  the shared custom glyph store.
- EditorScreen: add destination STEP. When opened from the volume STEP ICONS rows
  (`editor:step:<bucket>`), the save dialog saves into the step pack for that bucket (no name
  needed - the bucket is the identity; overwriting is expected). No DESIGN/ICON choice there.
- ToolDetail STEP ICONS rows: preview reads from the step pack; reset clears `stepicon_<bucket>`.
- Migration: on first read, if a legacy `volume_step_<bucket>` key holds a glyph id that still
  exists in the shared store, copy its bits into `stepicon_<bucket>` (pure function + test).

## 2. STEPS volume style

- STYLE segmented in VolumeControls gains a 4th pill: STEPS (keep pills compact so 4 fit;
  shorten labels if needed: BAR / RING / NUM / STEPS).
- VolumeIndicator style "steps": frame = the bucket glyph from the pack for the current volume
  bucket, composited with the built-in BAR level dots (existing composite renderer). Buckets
  without a saved glyph fall back to plain BAR for that render.
- The shared CUSTOM STYLES list (sun, x, ...) keeps working exactly as before, but no longer
  contains step icons (they never enter the shared store now).

## 3. Tests

- Step pack encode/decode round-trip; legacy migration; STEPS style bucket resolution and
  fallback; editor save-into-pack round-trip. All existing tests stay green.

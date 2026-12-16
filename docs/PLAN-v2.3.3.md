# Open Glyph v2.3.3 — export/import glyphs, designs and full backup

## Format (pure, tested)
- Single glyph file: `.glyph` JSON `{"version":1,"type":"design|icon","name":"...","frames":[{"durMs":200,"hex":"..."},...]}`.
  hex = the existing 169-dot frame encoding (uppercase, comma-free lines as stored). Encoder/decoder pure functions:
  `glyphToJson(name, type, frames)` / `parseGlyphJson(text)` -> Result (Ok / TooNew / Malformed).
- Backup file: `.glyphbackup` JSON `{"version":1,"glyphs":[...],"volumePacks":[{"id","name","active","steps":{bucket:hex}}],"settings":{key:value}}`.
  Settings = allowlist of keys (aodDesignId, volume style, tool enables, pack registry) - NO sensitive data exists in the app
  (no INTERNET permission), but the allowlist is still explicit and tested.

## Single export
- Design gallery: each design row gets an EXPORT action (long-press or trailing button) -> write to cache dir via
  FileProvider -> ACTION_SEND (share sheet: save to Drive, send to self, etc.). Filename `Name.glyph` (sanitized).
- Editor save dialog: after saving a new glyph, offer EXPORT (same flow) so a just-drawn glyph can be shared immediately.

## Single import
- Design gallery: IMPORT button (top, next to Draw new) -> OpenDocument for application/octet-stream + text/* + *
  with EXTRA_MIME_TYPES image/json-like set -> parse .glyph -> add to the custom store (name collision: append " (2)").
- Volume packs manager: IMPORT for `.glyph` files into the ACTIVE pack bucket picker is NOT in scope; keep pack import
  to the backup file only.

## Full backup / restore
- Settings screen: BACKUP section with EXPORT ALL -> share sheet (`.glyphbackup`), IMPORT ALL -> file picker -> merge
  (glyphs merged by name with collision rename, packs merged by id, settings overwritten from file, active pack from file).
- Confirmation dialog for IMPORT ALL: "Replace settings and add N glyphs, M packs?" (counts from the parsed file).

## Tests (pure)
- Round-trip single glyph JSON (multi-frame, unicode name), malformed/TooNew results.
- Backup round-trip: packs + settings + glyphs; merge semantics (collision rename, active pack restore).
- Filename sanitizing.

## Constraints
- Another agent is NOT running; you own the tree. No bash heredocs (python3 -c single-liners only).
- FileProvider must be declared (check manifest; add with a paths xml if missing). No INTERNET permission.
- Keep all existing routes/screens working; do not touch tools/visualizer.

## Version
versionCode 37 / versionName 2.3.3-alpha1. Commit per green group. Finish gate: tests + assembleDebug green +
a JVM test that round-trips a 3-frame glyph through both file formats.

# Spike results (Nothing Phone (4a) Pro)

Tested by Jernej on 2026-12-15 with the v0.1.0 release APK installed from GitHub (no adb, numbers not captured).

| ID | Question | Result |
|---|---|---|
| S9 | Install path | Release APK installed directly on the phone from the GitHub release. |
| F1 | Frame value format: 0-255 brightness or ARGB? | **0-255 brightness.** Gradient rendered as a smooth left-to-right fade. |
| F2 | Index 0 = top-left, row-major? | **Yes.** L-corner rendered as expected. **New fact: the matrix window is round.** The 13x13 grid sits behind a circular cut-out; corner LEDs are never visible. The engine clips to the circle (`inCircle`); designs stay inside the central 9x9 (x and y in 2..10). |
| S1 | App mode from a foreground service while another app is in the foreground | **Works.** The bounce animation showed with another app open and the phone face down. |
| S2 | Achieved fps at 5 / 10 / 20 / 30 | **All fine, motion smooth** (exact figures not captured; the spike screen showed "last achieved"). |
| S11 | AOD toy: listed, visible, minute tick, coexistence | **Works.** "Open Glyph Clock" appears under Settings > Glyph Interface > Flip to Glyph > Always-on Glyph Toy, shows HH over MM face down and updates every minute. |
| UX | On-screen preview | Was a square grid; the real matrix is round. The preview now draws only in-circle LEDs. |

Consequences for v1.0: app-mode tools may run from one foreground service; the AOD toy is one "Open Glyph" entry with a design picker; games and tools design within the round window.

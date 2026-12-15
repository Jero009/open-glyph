# Spike results (Phone (4a) Pro)

Phone build: ____   Android: ____   adb path (USB / wireless): ____

| ID | Question | Procedure | Result |
|---|---|---|---|
| F1 | Frame value format: 0-255 brightness or ARGB? | Spike screen: Gradient | |
| F2 | Index 0 = top-left, row-major? | Spike screen: L-corner | |
| S1 | Does app mode draw from the foreground service while another app is in the foreground? Shown with screen on? face down? screen off? | Service 10 s, press Home, open another app, then face down, then screen off | |
| S2 | Achieved fps at targets 5 / 10 / 20 / 30, battery feel | Service 10 s at each fps, read "achieved" | |
| S11 | AOD toy: bind log, EVENT_AOD cadence, clock visible face down, coexistence with app mode, Toys Manager deep link | Select toy in Settings > Glyph Interface > Flip to Glyph > Always-on Glyph Toy; logcat; `am start -n com.nothing.thirdparty/com.nothing.thirdparty.matrix.toys.manager.ToysManagerActivity` | |

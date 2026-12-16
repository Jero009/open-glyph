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

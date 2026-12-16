#!/usr/bin/env python3
"""Writes /tmp/test.gif for manual GIF-import verification in the Open Glyph editor.

A bright disc sweeps left -> right over a dim gradient; frame durations vary
(80 ms, 80 ms, 80 ms, 40 ms) so the import path's per-frame timing is exercised.

Usage: python3 tools/make_test_gif.py
Then in the app: Editor > IMPORT GIF > pick /tmp/test.gif (push it onto the device first).
"""
from PIL import Image, ImageDraw

FRAMES = 8
SIZE = 104
DURATIONS = [80, 80, 80, 40] * 2  # ms per frame, total 1600 ms

imgs = []
for i in range(FRAMES):
    im = Image.new("RGB", (SIZE, SIZE), (0, 0, 20))
    d = ImageDraw.Draw(im)
    x = 16 + i * (SIZE - 32) // (FRAMES - 1)
    d.ellipse([x - 16, 32, x + 16, 64], fill=(255, 255, 255))       # the moving dot
    d.ellipse([x - 8, 40, x + 8, 56], fill=(255 * i // FRAMES, 128, 0))
    d.rectangle([0, SIZE - 8, SIZE, SIZE], fill=(i * 31 % 256, 90, 160))  # colour-cycled strip
    imgs.append(im)

imgs[0].save("/tmp/test.gif", save_all=True, append_images=imgs[1:], duration=DURATIONS, loop=0)
print("wrote /tmp/test.gif: %d frames, %d ms total" % (FRAMES, sum(DURATIONS)))

#!/usr/bin/env python3
"""Generates app/src/main/res/drawable/ic_launcher_foreground.xml: a 13x13 dot-motif G."""
import math

N = 13
MASK = {
    2:  [4, 5, 6, 7, 8],
    3:  [2, 10],
    4:  [2, 10],
    5:  [2],
    6:  [2, 8, 9, 10],
    7:  [2, 10],
    8:  [2, 10],
    9:  [3, 9],
    10: [4, 5, 6, 7, 8],
}

def in_circle(x, y):
    c = (N - 1) / 2.0
    return (x - c) ** 2 + (y - c) ** 2 <= (N / 2.0) ** 2

def gen_mask():
    # thicker G: every mask dot lights the dot and its neighbours inside the letter body
    body = set()
    for y, xs in MASK.items():
        for x in xs:
            body.add((x, y))
    return body

# 1 px strokes are thin at 108dp; widen the letter to 2 px where possible:
def widen(body):
    out = set(body)
    for (x, y) in body:
        out.add((x + 1, y))  # horizontal strokes widen to the right
    # vertical stem: widen columns 2..3 together, right side 9..10
    return out

body = widen(gen_mask())
dots = [(x, y) for (x, y) in body if in_circle(x, y)]

# ASCII check
for y in range(N):
    print("".join("O" if (x, y) in dots and in_circle(x, y) else ("." if in_circle(x, y) else " ") for x in range(N)))

S = 6.5      # grid spacing in dp on the 108 viewport
C = 54.0     # centre
R = 2.55     # dot radius

paths = []
for (x, y) in sorted(dots, key=lambda p: (p[1], p[0])):
    cx = C + (x - 6) * S
    cy = C + (y - 6) * S
    r = R
    d = (f"M{cx - r:.2f},{cy:.2f} a{r:.2f},{r:.2f} 0 1,0 {2 * r:.2f},0 "
         f"a{r:.2f},{r:.2f} 0 1,0 {-2 * r:.2f},0 Z")
    paths.append(d)

xml = ('<vector xmlns:android="http://schemas.android.com/apk/res/android" '
       'android:width="108dp" android:height="108dp" '
       'android:viewportWidth="108" android:viewportHeight="108">\n'
       '    <path android:fillColor="#FFFFFF" android:pathData="' + " ".join(paths) + '"/>\n'
       '</vector>\n')

with open("app/src/main/res/drawable/ic_launcher_foreground.xml", "w") as f:
    f.write(xml)
print(f"wrote {len(dots)} dots")

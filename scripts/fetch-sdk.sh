#!/usr/bin/env bash
# Fetches Nothing's Glyph Matrix SDK 2.0 into app/libs (gitignored).
# The SDK is proprietary (Nothing Developer Programme EULA): usable inside your
# app, not redistributable, no commercial use. That is why it is never committed.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p app/libs
URL=https://raw.githubusercontent.com/Nothing-Developer-Programme/GlyphMatrix-Developer-Kit/main/glyph-matrix-sdk-2.0.aar
SHA=be00ee9cd7115f6b11984c6e31fe98e298fb726940d1555063610685ef3bbf29
curl -fL -o app/libs/glyph-matrix-sdk-2.0.aar "$URL"
echo "$SHA  app/libs/glyph-matrix-sdk-2.0.aar" | sha256sum -c -

# Open Glyph

Free, open source Glyph Matrix toys and tools for the Nothing Phone (4a) Pro.
A community reimplementation of the Glyph Toybox feature set. MIT licensed, no ads,
no purchases, no account, no network permission. Phone (3) support is planned.

Status: v0.1 spike build (frame engine, Always-On clock toy, app-mode service, fps test).

## Build
    scripts/fetch-sdk.sh        # downloads Nothing's SDK (see note), checks sha256
    JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 ./gradlew :app:assembleDebug

## Glyph Matrix SDK notice
The Glyph Matrix SDK (`glyph-matrix-sdk-2.0.aar`) is proprietary software of Nothing
Technology Limited, licensed under the Nothing Developer Programme EULA: it may be used
inside your app through its public APIs, it must not be redistributed, and commercial
use is prohibited without Nothing's written permission. This project is non-commercial
and never ships the SDK; each builder downloads it from Nothing's official kit.
"Nothing" and "Glyph" are trademarks of Nothing Technology Limited. Not affiliated.

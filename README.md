# Colony for Android

A native Kotlin spectator client for Mars: Watney’s Outpost – Colony, for Android TV and Android phones/tablets. It uses the server’s public spectator API; it has no game-playing controls, rules engine or WebView.

Release candidate under QA: secure QR device pairing, public and invited private game discovery, a read-only live stream, and native spectator screens. This branch is not a qualified release; device, integration and visual qualification are still in progress. QR pairing requires the companion Colony 1.5.1 server update.

Upstream: [Colony](https://github.com/astro-game-lab/mars-watneys-outpost-colony) (stable v1.5.0 baseline; any required server changes versioned separately). See [development notes](DEVELOPMENT.md), [release packaging](RELEASE.md) and [asset terms](LICENSE-ASSETS.md).

## Build

Install Android SDK platform 36 and Build Tools 35.0.0, a JDK 21, and set ANDROID_HOME. Run `bash scripts/generate-fixtures.sh` and then `./gradlew :app:assembleDebug :app:lintDebug test`. Use an Android AVD with `./gradlew :app:connectedDebugAndroidTest` for on-device tests.

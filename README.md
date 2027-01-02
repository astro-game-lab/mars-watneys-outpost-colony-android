# Colony for Android

A native Kotlin spectator client for Mars: Watney’s Outpost – Colony, for Android TV and Android phones/tablets. It uses the server’s public spectator API; it has no game-playing controls, rules engine or WebView.

Native spectator candidate 1.2.0 RC3: secure QR device pairing, public and invited private game discovery, read-only live streams and native spectator screens. Supports all seven Discovery scenarios in Colony 1.7.0 and all ten earlier Prosperity scenarios for 3–6 players, including the approved board art, fixed Carrier origin chevrons, public asset labels and map-stable top overlays. QR pairing requires Colony 1.5.1 or newer; public VP-card totals require Colony 1.5.2. Prosperity requires Colony 1.6.0 or later; Discovery requires the matching 1.7.0 public spectator contract. Install over the earlier project-signed APK to retain authorization.

Upstream: [Colony](https://github.com/astro-game-lab/mars-watneys-outpost-colony) (compatible candidate 1.7.0 RC3; server changes versioned separately). See [development notes](DEVELOPMENT.md), [release packaging](RELEASE.md) and [asset terms](LICENSE-ASSETS.md).

## Build

Install Android SDK platform 36 and Build Tools 35.0.0, a JDK 21, and set ANDROID_HOME. Run `bash scripts/generate-fixtures.sh` and then `./gradlew :app:assembleDebug :app:lintDebug test`. Use an Android AVD with `./gradlew :app:connectedDebugAndroidTest` for on-device tests.

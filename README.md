# Colony for Android

A native Kotlin spectator client for Mars: Watney’s Outpost – Colony, for Android TV and Android phones/tablets. It uses the server’s public spectator API; it has no game-playing controls, rules engine or WebView.

Development is underway. Stage 0 is a native build/emulator qualification probe only. The completed app is planned to provide secure device pairing, live match browsing and watching, and the original game board and spectator interface.

Upstream: [Colony](https://github.com/astro-game-lab/mars-watneys-outpost-colony) (stable v1.5.0 baseline; any required server changes versioned separately). See [development notes](DEVELOPMENT.md) and [asset terms](LICENSE-ASSETS.md).

## Build

Install Android SDK platform 36 and Build Tools 35.0.0, a JDK 21, and set ANDROID_HOME. Run `./gradlew :app:assembleDebug :app:lintDebug test`. Use an Android AVD with `./gradlew :app:connectedDebugAndroidTest` for on-device tests.

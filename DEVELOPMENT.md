# Development
- Native Kotlin and Jetpack Compose. No WebView. Viewer-only data flows.
- JDK 21 for Gradle and Kotlin toolchain; JVM bytecode targets Java 17. Gradle 8.13, Android Gradle plugin 8.13.2, Kotlin 2.2.21, Compose BOM 2025.12.00. Versions are pinned in the catalog and wrapper.
- compile/target SDK 36, min SDK 28 (confirm with emulator matrix).
- Main application ID: `com.astrogamelab.colony.android`. Standalone application versioning begins at 1.0.0; development builds are not releases.
- TV and phone/tablet launch intent filters share one landscape Activity. The native UI uses original game art and the approved launcher artwork. The public projection and deterministic world transform are independent from the Android UI.
- Test with deterministic synthetic public-state fixtures only. Never commit credentials, keystores, live user data, private hands or hidden map seeds.
- Release builds and approval of production native gateway or web-server changes are separate gates. No release publication before QA and owner sign-off.

- Protocol fixtures: run `bash scripts/generate-fixtures.sh` (Node 24, public pinned Colony source). Generated synthetic public snapshot/delta files are ignored; immutable commit and fixture SHA-256 manifest are tracked. The generator uses the engine only in tests, not in Android runtime.

- The initial native client consumes protocol v1 and the QR-only additive 1.5.1 gateway. Authentication tokens are encrypted at rest with Android Keystore, never put in QR or URL parameters. In-device HTTP mutation routes are limited to spectator admission, invitation rejection, leaving and device authorization.
- Native 1.1.0 supports the Colony 1.6.0 Prosperity public projection (v5) alongside earlier profiles. Release qualification pins the exact stable upstream code and covers 146 configurations, including the native panel-overlay, Carrier and Logistics Hub rendering regressions. No game-player actions or private assets are consumed.
- Native geometry is compared to the exact upstream decorative route for each supported configuration. Source screenshots, device qualification and live integration remain release gates.

- CI storage: the checked, unsigned release APK is retained for seven days for the existing signing and qualification gate. Passing diagnostic output stays in job logs; artifacts contain only small failure diagnostics and expire after one day. Build, gateway, Google TV, tablet and phone checks remain mandatory.

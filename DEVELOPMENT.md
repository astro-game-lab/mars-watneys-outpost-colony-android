# Development
- Native Kotlin and Jetpack Compose. No WebView. Viewer-only data flows.
- JDK 21 for Gradle and Kotlin toolchain; JVM bytecode targets Java 17. Gradle 8.13, Android Gradle plugin 8.13.2, Kotlin 2.2.21, Compose BOM 2025.12.00. Versions are pinned in the catalog and wrapper.
- compile/target SDK 36, min SDK 28 (confirm with emulator matrix).
- Main application ID: `com.astrogamelab.colony.android`. Standalone application versioning begins at 1.0.0; development builds are not releases.
- TV and phone/tablet launch intent filters share one landscape Activity. Stage 0 exercises native Compose and remote/touch input. Temporary Stage 0 launcher art is not the final approved asset set.
- Test with deterministic synthetic public-state fixtures only. Never commit credentials, keystores, live user data, private hands or hidden map seeds.
- Release builds and approval of production native gateway or web-server changes are separate gates. No release publication before QA and owner sign-off.

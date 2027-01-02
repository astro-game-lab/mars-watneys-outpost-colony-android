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


## Discovery native public contract

- Candidate 1.2.0 RC3 (versionCode 16) handles engine v6, seven explicit scenario profiles and all four seat counts. Prior 146 fixtures must match the accepted 1.1.0 digest exactly; the generated manifest drives sharding and full profile checks.
- `DiscoveryModel.kt` defines the strict nested v6 DTOs and validates visible geometry, ownership, cargo capacity/identity, profile and public mission scores. The existing envelope, pairing and read-only network model are unchanged.
- `DiscoveryGeometry.kt` ports the shared SVG layout using only public DTOs. JVM tests compare each visible Rover and Depot cargo against exact upstream JS world coordinates, including actual committed transition scenes, the fixed 42-unit guide gutter, adaptive outer cargo and transit placement. New original PNG bytes and source-derived guide costs/instructions are verified against the pinned upstream.
- Native Compose renders separate Mission progress lanes, public player score breakdown, facility and cargo inspections; map-stable top panels, D-pad Pan/Back and touch zoom remain. The new emulator matrix captures every Discovery scenario in each seat-count band and verifies lane and modal semantics. Passing capture hashes stay in logs; no new passing diagnostic upload.
- The isolated Worker gateway harness admits public Base and Discovery games and private invited Discovery, checks live deltas/reconnect, leave and authorization refresh. No player API access is added to the app.
- Both upstream scripts and the fixture manifest pin Colony 1.7.0 RC3 at `7768d9f11c3f486c07b6bfa348f6651c30502983` (tree `c43749f52a3b577c12da8ff66676bb254da81fc1`). The manifest covers 174 configurations (146 legacy, 28 Discovery) and 37 Discovery transition scenes; qualification independently regenerates all fixtures and guide data and verifies source artwork bytes. Never use mutable concept or development snapshots as a release pin.

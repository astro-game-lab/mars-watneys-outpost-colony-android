# Colony Android release packaging

The app uses package ID `com.astrogamelab.colony.android`. The release signing identity is a dedicated Colony project key; its SHA-256 certificate fingerprint is `13:C9:DE:87:31:FC:45:73:E4:91:5C:B6:57:E6:D4:25:DA:DC:A6:DD:EF:42:D3:8C:C8:17:E4:8E:60:2A:EF:A8`. The encrypted private-key backup is held by the owner outside the repository. Never commit or publicly distribute a keystore, password, native API credential, or personal authorization QR proof.

An installable RC APK is produced from a qualified immutable source commit with `scripts/package-rc.sh`; JDK 21 and Android SDK build-tools 35.0.0 are required. Set the explicit owner-approved keystore and alias through protected environment variables described by the script. The script verifies the RC version, aligns the release APK for 16 KiB native-library pages, signs it, checks the signature and writes SHA256SUMS. Keep the source archive, exact commit, qualification reports, certificate fingerprint and artifact digest together. Stable and RC APKs must use the same signing certificate so updates install over existing versions.

No APK or AAB is automatically published through pull-request CI. Release only after acceptance and explicit owner approval; do not include debug-only fixture activities or test resources in release APKs. A Stage 0 debug-signed development probe must be uninstalled before installing the project-signed RC if Android reports a signature mismatch.

For the optional hour-long transport soak use `scripts/soak-native.sh` with the pinned, locally packaged upstream repository. It uses a synthetic isolated Worker, never the live service.

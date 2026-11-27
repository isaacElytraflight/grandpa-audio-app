# Release signing

Every update Android will accept on a tablet already running Grandpa Audio must be signed with the **same** certificate as the first release install. Losing this key, or switching to a new one, means the tablet has to uninstall the app (and its downloaded audio and saved places) before a new copy can be installed.

## Key

| | |
|---|---|
| Alias | `grandpa-audio` |
| Algorithm | RSA 4096, SHA256withRSA |
| Certificate SHA-256 | `66:99:51:89:AD:4B:7F:53:50:A8:BB:41:A3:5D:78:8A:21:AA:EB:91:F1:61:3A:79:70:6E:55:B0:3A:A8:B2:B3` |
| Validity | 26 Nov 2026 through 2 Nov 2126 (America/Los_Angeles) |

The keystore and passwords are **not** in this repository. They live only on the build machine:

- Primary: `/home/box/secrets/grandpa-audio/` (directory mode 700; files mode 600)
- Backup copy: `/home/box/agent-data/backups/grandpa-audio-signing/` (same permissions)

Keep a copy of that folder somewhere else safe as well (an offline drive or a password manager). Never commit `*.jks`, `*.keystore`, `*.p12`, or `keystore.properties`.

## Building a signed release

1. Place a `keystore.properties` file in the project root (gitignored), using `keystore.properties.example` as a template, **or** set:

   - `GRANDPA_AUDIO_STORE_FILE`
   - `GRANDPA_AUDIO_STORE_PASSWORD`
   - `GRANDPA_AUDIO_KEY_ALIAS`
   - `GRANDPA_AUDIO_KEY_PASSWORD`

   Environment variables override the file when both are present.

2. Build:

   ```bash
   ./gradlew assembleRelease
   ```

   The signed APK is written to `app/build/outputs/apk/release/app-release.apk` and also copied to `app/build/outputs/apk/release/grandpa-audio-v<versionName>.apk`.

3. Confirm the signature (SDK `build-tools`):

   ```bash
   apksigner verify --print-certs --verbose app/build/outputs/apk/release/grandpa-audio-v1.0.0.apk
   ```

   The SHA-256 certificate digest must match the fingerprint above.

`./gradlew assembleDebug` still works without the keystore (debug builds use Android's debug key, which **cannot** update a release install).

## Shipping an update later

1. Increase `versionCode` (required; Android and Obtainium both need it to go up) and `versionName` in `app/build.gradle.kts`.
2. `./gradlew assembleRelease`, then verify with `apksigner` as above.
3. Create a new GitHub release (tag like `v1.0.1`) and attach the signed APK as `grandpa-audio-v1.0.1.apk`. One APK per release keeps Obtainium's silent install working.
4. Tablets that already have the app through Obtainium should pick the update up on the next background check. See [OBTAINIUM.md](OBTAINIUM.md).

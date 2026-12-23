# Spotton

Spotton by Daemonlogic is an on-device Android app for Binance Spot buy-low / sell-high slot rotation.

- Organization: Daemonlogic
- Package: `com.daemonlogic.spotton`
- Spec: [`Spotton PRD & TRD (BDD Specification).md`](./Spotton%20PRD%20%26%20TRD%20(BDD%20Specification).md) v1.0
- Plan: [`PLAN.md`](./PLAN.md)
- Platform: Android, `arm64-v8a`, Kotlin 2.2.21, Jetpack Compose, Material 3

## Modules

| Module | Role |
| :--- | :--- |
| `:app` | Compose shell, Session API Key Manager screen, workers, foreground service |
| `:core-domain` | Pure Kotlin models, `BigDecimal` math, slot sizing, slot state machine, session contract |
| `:core-data` | Room database and repositories (Phase 3) |
| `:core-binance` | JVM module: OkHttp transport, HMAC signing, session validator (clock sync + account check) |
| `:core-ml` | ONNX adapter, model manager, `ModelArtifacts` pin, parity gate (Phase 4) |
| `:core-storage` | JVM module: ephemeral `SessionVault` (zeroable `CharArray`) and `SessionController` |

## Model artifacts

ONNX files are shipped as GitHub Release assets and never committed to Git history. `.gitignore` blocks `*.onnx` and `*.safetensors`.

- Release: `models-chronos3-mini-onnx-v1`
- Asset: `chronos3-mini-c512-h64-int8.onnx`
- Source model: `amazon/chronos-3-mini` (Apache-2.0)
- Size: `50,081,177` bytes
- SHA-256: `6f9f2d01d3b11dea5729c497095fddf32a19dd36cdf6d2cfa1f62a5daa4510df`
- Manifest: `config/model-manifest.json` (also attached to the release as `manifest.json`)

The asset was mirrored from the verified AlphaPulse baseline by `.github/workflows/mirror-model.yml`, which checks exact size and SHA-256 before upload. `ModelArtifacts` pins the Spotton URL, size and hash. Verification always recomputes SHA-256 on mount; `length:lastModified` is never trusted.

Baseline v1 has 9 quantiles (0.11-0.91) and no native `min`/`max` outputs or covariates. The full-capability export (103 quantiles, native `max`/`min`, covariates) publishes as `models-chronos3-mini-onnx-v2` after the Phase 4 tail parity gate.

## Build and check

Requires JDK 17 and Android SDK platform 36 with build-tools 36.0.0.

```bash
bash tools/ci/check_no_key_persistence.sh
bash tools/ci/check_no_signing_keys_committed.sh
bash tools/ci/check_no_destructive_migration.sh
gradle :core-domain:test :core-storage:test :core-binance:test :core-ml:test
gradle :app:testDebugUnitTest          # Robolectric Compose UI tests
gradle ktlintCheck detekt
gradle :app:assembleDebug :app:lintDebug
```

CI (`.github/workflows/ci.yml`) runs the zero-persistence scan, the signing-key scan, the destructive-migration guard, ktlint, detekt, Android Lint, the JVM unit tests and the Robolectric Compose UI tests on every pull request and push to `main`.

## Release, signing and in-place updates

Every release installs as an in-place update over the installed app. `applicationId = "com.daemonlogic.spotton"` never changes.

- **Version:** `version.properties` holds `versionCode` and `versionName`. Bump `versionCode` by at least +1 on every release. Keep `versionName` SemVer and tag the release `v<versionName>`.
- **Signing key:** one permanent RSA-4096 release keystore, generated once with `bash tools/release/generate_release_keystore.sh`. It is valid until 2054 (> 22 October 2033). The keystore lives in `keys/` (Git-ignored, never committed) and in GitHub Actions secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Its certificate SHA-256 is pinned in `config/release-cert.sha256`.
- **Local signed release build:**
  ```bash
  set -a; . keys/release-secrets.env; set +a
  KEYSTORE_PATH="$PWD/keys/spotton-release.jks" gradle :app:assembleRelease
  bash tools/release/verify_release_apk.sh app/build/outputs/apk/release/app-arm64-v8a-release.apk
  ```
  A release task fails when the signing variables are missing. There is no debug-key fallback.
- **Release gate:** `.github/workflows/release.yml` runs on tag push. Before publish, `tools/release/verify_release_apk.sh` checks the package name, checks the new `versionCode` is strictly greater than the previous release's `versionCode`, and checks `apksigner verify --print-certs` against `config/release-cert.sha256`.
- **Model and data reuse:** `ModelStore` keeps the ONNX file under `filesDir/models/chronos` (never `cacheDir`). On every mount it verifies SHA-256 and reuses the existing file untouched, so an update downloads 0 bytes. A download starts only when the file is missing, is corrupt, or the pinned SHA-256 changed. `PersistentAppStorage` gives the same persistent root to the app. Room schema changes must use explicit migrations; `fallbackToDestructiveMigration` is banned by CI.
- **Upgrade QA (Phase 7/8):** `bash tools/release/verify_inplace_upgrade.sh <apk-N> <apk-N+1>` installs release N, waits for the model download, snapshots data, installs release N+1 with `adb install -r`, and checks (a) no `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, (b) data persists unchanged, (c) the model file mtime, size and SHA-256 are unchanged with no `.part` file.

## Phase status

- **Phase 1 done:** multi-module skeleton, domain models, `BigDecimal` order math, dynamic slot sizing, pure slot state machine, section 9 defaults, pinned `ModelArtifacts`, dark emerald theme shell, ARM64-only build split, CI stage 1 and unit tests.
- **Phase 2 done:** ephemeral in-memory `SessionVault` (zeroable `CharArray`, wiped on lock and after a 30 s background grace window), `SessionController` (validate before unlock), Binance clock sync via `/api/v3/time` with sized `recvWindow`, signed `/api/v3/account` Spot permission check, Session API Key Manager screen with the PRD copy, `FLAG_SECURE`, clipboard paste warning with one-tap clear, Paper Mode note, and Robolectric Compose UI tests.
- **Update continuity done:** `version.properties` with monotonic `versionCode`, immutable `applicationId`, release signing from GitHub Actions secrets with no debug fallback, pinned certificate fingerprint gate, persistent `ModelStore` with SHA-256 reuse (0 bytes on update), persistent `PersistentAppStorage` paths, destructive-migration guard, and the `verify_inplace_upgrade.sh` QA script.

Next: Phase 3 (Room universe cache, coin funnel, daily and hourly workers).

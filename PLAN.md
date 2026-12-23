# Spotton — Delivery Plan

Source: `Spotton PRD & TRD (BDD Specification).md` (v1.0, 23 Dec 2026).
Goal: ship `com.daemonlogic.spotton` (Android, arm64-v8a, Kotlin, Compose, Room, ONNX Runtime, Binance Spot) as a signed production app with a green CI pipeline.

## 1. Ground Rules

- **Scope:** every scenario in Epics 1–6 and every NFR in section 8. Section 9 defaults are settings, not hardcoded values.
- **Platform:** Android only, `arm64-v8a`. No iOS, no web, no backend of our own.
- **Money math:** `BigDecimal` only in order, fee, slot and sizing paths. No `Double`/`Float` there.
- **Credentials:** RAM only, zeroable `CharArray`. Never on disk, in logs or in backups.
- **No fake forecasts:** if the ONNX model is missing or fails, the symbol is skipped. No synthetic fallback.
- **Build only what the PRD asks for.** Everything else becomes a follow-up.

## 2. Phase 0 Verified Answers (Closed)

| # | Question | Status | Answer |
| :--- | :--- | :--- | :--- |
| Q1 | Is `amazon/chronos-3-mini` available, with an FP32/F16 parity reference? | Verified | Public on Hugging Face (Apache-2.0), 46M params, 103 quantile levels (0.001–0.999), native `sum`/`max`/`min`, covariates. FP32 reference: `Chronos3Model.from_pretrained(..., dtype=float32)` with `chronos-forecasting==3.0.0`. |
| Q2 | Does `onnxruntime-android:1.31.0` resolve on Maven, and does the model run? | Verified | AAR resolves on Maven Central (`onnxruntime-android:1.31.0`, ~52.6 MB). Baseline ONNX loads and runs with ONNX Runtime CPU (17–20 ms per window on this 2-core build VM). On-device run stays a Phase 7 item. |
| Q3 | Pinned artifact URL, size, SHA-256 | Verified | Mirrored as Spotton Release asset `models-chronos3-mini-onnx-v1`, file `chronos3-mini-c512-h64-int8.onnx`, size `50,081,177` bytes, SHA-256 `6f9f2d01d3b11dea5729c497095fddf32a19dd36cdf6d2cfa1f62a5daa4510df`. Copied into `ModelArtifacts`. |
| Q4 | Benchmark devices | Open for Phase 7 | One 8 GB+ arm64 device class for release measurements. |
| Q5 | Binance test environment | Open for Phase 7 | Test key policy is a Phase 7 entry gate. Paper mode is the default. |
| Q6 | Signing and pipeline secrets | Set up | One permanent release keystore (`keys/spotton-release.jks`, never committed; valid until 2054) is stored in GitHub Actions secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Its certificate SHA-256 is pinned in `config/release-cert.sha256`. |

### Baseline artifact facts (v1)

- Input `context` [1, 512] float32, output `quantiles` [1, 9, 64] float32 (9 quantiles, 0.11–0.91).
- No native `min`/`max` outputs and no covariates in v1. `q01`/`q99` tails are not present.
- Full-capability re-export (103 quantiles + native `max`/`min` + covariates) is Phase 4 work and publishes as `models-chronos3-mini-onnx-v2` with a new SHA-256 pin. Tag `v1` stays intact for rollback.
- `Qwen3-Embedding-0.6B` text steering stays disabled on mobile.
- Fine-tuning is not available upstream. Learning stays outside the frozen weights (trade ledger + local calibrator).

### Artifact handling rules

- The binary is a GitHub Release asset only. Never commit `*.onnx` or `*.safetensors` to Git history; `.gitignore` blocks both.
- Mirror workflow: `.github/workflows/mirror-model.yml` downloads the AlphaPulse baseline, checks exact size and SHA-256, and uploads it plus `manifest.json` to the Spotton release. It aborts on any mismatch.
- `ModelArtifacts` points `repoId` and `explicitDownloadUrl` at `Hakim3691/Spotton`, with the same `sizeBytes` and `sha256`.

## 3. Workstreams

Five parallel tracks, one owner each.

1. **Platform & Core Contract** — Gradle multi-module project, domain models, settings store, theme, navigation.
2. **Data & Binance** — Room schema, universe sync, funnel, REST client, WebSocket user data stream, clock sync, reconciliation.
3. **ML & Export** — Python export, INT8/full and mixed precision, parity gate, ONNX adapter, model manager, diagnostics.
4. **Trading Engine** — capital and slot sizing, hourly gated scan, ranking, state machine, timeouts, sell/OCO placement, cooldown and recycle.
5. **Security, QA & Release** — zero-persistence tests, Compose UI tests, BDD scenarios, accessibility, CI stages 1–5, release publishing.

## 4. Module Layout

| Module | Holds |
| :--- | :--- |
| `:app` | Compose screens, navigation, view models, foreground service, WorkManager workers, `FLAG_SECURE` |
| `:core-domain` | Pure Kotlin: models, `BigDecimal` math, slot state machine, funnel rules, ranking rules, interfaces |
| `:core-data` | Room entities and DAOs, repositories, ledger export |
| `:core-binance` | REST client, request signing, weight tracking, backoff, WebSocket, response mapping |
| `:core-ml` | ONNX session, `Chronos3Adapter`, model manager, SHA-256 manifest, diagnostics metrics |
| `:core-storage` | Ephemeral session vault, settings store; no credential fields in any entity |
| `tools/export` | `export_chronos3_onnx.py`, parity script, manifest generator |

## 5. Phased Plan

Each phase ends with a gate. A gate means: the listed checks pass and a demo shows the behavior.

### Phase 0 — Verification & Artifact Mirror (done)

Status: **complete for the baseline**.

- Model page, FP32 reference, `chronos-forecasting==3.0.0`, and `onnxruntime-android:1.31.0` confirmed.
- Baseline artifact downloaded, size and SHA-256 matched exactly, then renamed to the final filename.
- ONNX Runtime CPU load and inference pass; shapes and 3 timed runs recorded.
- Spotton GitHub repo `Hakim3691/Spotton` created. Release `models-chronos3-mini-onnx-v1` created with manifest.
- Asset upload runs through `.github/workflows/mirror-model.yml` because the binary cannot be read by the release upload tool.
- `config/model-manifest.json` and `ModelArtifacts` pin the mirrored URL, size and SHA-256.
- Open items Q4–Q6 move to Phase 7 and Phase 8 entry gates.

Gate 0: PASS for artifact identity, hash and local inference. On-device run is Phase 7.

### Phase 1 — Skeleton & Contracts (week 1)

- Gradle project with the modules above. Kotlin 2.x, Compose, Material 3 dark emerald theme with tabular numerals.
- Domain models: `SymbolRules`, `Slot`, `SlotState`, `CandidateScore`, `Forecast`, `FeeConfig`, `Settings`.
- State machine as a pure function: `BUY_PENDING → HOLDING → SELL_PENDING → COOLDOWN`, plus cancel, dust, timeout and kill paths.
- `BigDecimal` helpers: rounding to `tickSize`/`stepSize`, min-notional check after fees, required notional with buffer, sell price floor.
- Settings store for all section 9 defaults. `paperMode = true` on first install.
- Interfaces for Binance gateway, model, ledger and session vault, so other tracks can work against them.
- CI stage 1 (ktlint, detekt, Lint) wired from the first commit.

Gate 1: build passes, unit tests for rounding, sizing and the state machine pass, CI stage 1 green.

### Phase 2 — Security & Session (done)

Status: **complete**.

- `:core-storage` is now a JVM module. `SessionVault` holds keys in zeroable `CharArray` buffers. It wipes them on lock, on unlock over old keys, in `withCredentials` copies, and after the background grace window (default 30 s).
- `SessionController` runs validation before unlock. A failed validation never leaves keys in the vault. Validator exceptions map to `NETWORK`.
- `:core-binance` is now a JVM module. `BinanceSessionValidator` syncs clock via `GET /api/v3/time`, sizes `recvWindow = 5000 + |offset|` (capped at 60 s), signs `GET /api/v3/account` with HMAC SHA-256, and requires `canTrade` plus `SPOT` permission. `BinanceSignature` is checked against the Binance documentation vector.
- OkHttp is pinned to `4.12.0`. OkHttp 5 pulls `okhttp-android`, which needs compileSdk 37; this project compiles against 36.
- Session API Key Manager screen uses the exact copy from scenarios 1.1.1 and 5.3.1: header, status pill, mandate, key and secret fields with icons, clear button, show/hide toggle, pill CTA with inline spinner, clipboard paste warning with one-tap clear, and a Paper Mode note with the `$100.00` default.
- `FLAG_SECURE` is set by `SecureScreen` while the key manager is on screen and cleared when it leaves composition.
- `SpottonApplication` observes the process lifecycle: background start arms the wipe, a handler wipes at grace expiry, and foreground return cancels it or wipes if grace already passed.
- `android:allowBackup="false"` was already set in Phase 1.
- CI keeps the zero-persistence scan. It now also runs `:core-storage:test`, `:core-binance:test` and a separate Robolectric Compose UI test job for `:app:testDebugUnitTest`.
- Compose UI tests cover locked, filled, validating, unlocked, paper mode, live mode, clipboard warning and failure message states.

Gate 2: PASS. Unlock, wipe and background-zero tests pass. Static persistence check is green. Not verified on a physical device (no device in this environment); that stays a Phase 7 item.

### Phase 3 — Universe, Funnel & Scheduling (week 2–3)

- Room schema for universe cache, symbol rules, slots and ledger. Every schema change ships an explicit `Migration` or `@AutoMigration`; `fallbackToDestructiveMigration` is banned and checked in CI (`tools/ci/check_no_destructive_migration.sh`). Schema JSON is exported so migrations are testable.
- Daily worker: `exchangeInfo` filter (`TRADING`, quote asset, no leveraged tokens, no stablecoin pairs), save `tickSize`, `stepSize`, `minQty`, `minNotional`.
- 24-month gate (`>= 730` daily candles) and 12-month gates (`return1Y > 0`, `return90D >= -15%`). Latest delta candle only after seed.
- On-device CPU guard: no scan when battery `< 15%` and not charging, or thermal `SEVERE`+.
- Hourly gated scan worker: free-capital gate first, then BTC regime gate.
- Weight tracking below 60%, backoff on 429/418.
- WorkManager scheduling with next-scan timestamp exposed to the UI.

Gate 3: funnel tests with recorded fixtures pass. Worker dry run shows shortlist and next-scan time.

### Phase 4 — Chronos-3 ML Pipeline & Parity Gate (week 3–5)

- `tools/export/export_chronos3_onnx.py`: full INT8 and mixed precision (heads in FP32).
- Parity script over trend, chop and high-wick windows. Compares `q01`, `q99`, `max`, `min` against FP32. Threshold: mean and p95 error `<= minNetEdgeBps / 2`. Fails the build; switches to mixed precision if INT8 fails.
- Manifest JSON: filename, byte size, SHA-256, model name, parity status.
- Model manager: atomic `.part` download into persistent app-private `filesDir/models/chronos` (never `cacheDir`), size and SHA-256 check, rename on pass, delete on fail, always verify SHA-256 on mount. An existing verified file is reused untouched, so app updates download 0 bytes. `ModelStore` in `:core-ml` implements this and is tested.
- `Chronos3Adapter`: 512-length context, gap rules (interpolate interior, drop leading, carry forward trailing, pad by repeating first value), no caller normalization, non-finite values exclude the symbol, monotonic repair per step, horizon steps `1..64`.
- Diagnostics: latency, peak RSS, hash status, parity badge, download progress with retry.
- Qwen3 text encoder stays out of the build.

Gate 4 (mandatory): parity pass on the chosen artifact, SHA-256 pinned, on-device inference runs, no fallback forecast path exists.

### Phase 5 — Trading Engine (week 4–6, after Phase 3 and early Phase 4)

- Capital settings: paper and live default to `$100.00`, editable, validated positive.
- Dynamic slot sizing: `RequiredNotional = minNotional × (1 + buffer)`, slot opens only when available balance covers it, optional max-slots cap.
- Ranking: fee-adjusted reward-to-risk and velocity, spread penalty, drop coins below fee-net edge.
- Buy placement: `LIMIT_MAKER`, `BigDecimal` rounding, min-notional check after non-BNB fee.
- `T_buy_eta` timeout with grace bars; cancel remainder; partial fill above min-notional becomes `HOLDING`, below becomes dust and `COOLDOWN`.
- Fill detection: user data stream with 15–30 s active-order poll fallback.
- Immediate `LIMIT` sell, or `OCO` when stop-loss is on; sell price floor `entry × (1 + buyFee + sellFee + minNetEdge)`.
- Cooldown per symbol; instant recycle to next ranked candidate.
- Stuck-trade policy: `HOLD`, `NOTIFY_USER`, `STOP_EXIT`.
- Kill switch: two-step sheet (pause and cancel buys, then emergency flatten behind a second confirmation).
- Reconciliation on startup and unlock against `openOrders` and `account` before any new buy.
- Paper mode uses public endpoints and simulated fills.

Gate 5: BDD tests for the state machine, timeout, sell floor, dust, cooldown, kill switch and reconciliation pass with mocked Binance. Demo shows a full paper trade cycle.

### Phase 6 — Screens & Accessibility (week 5–7, parallel)

- Dashboard: mode chip, capital and slot capacity card, kill switch, download banner.
- Active slots list and detail sheet with countdown, forecast summary, `minNotional`, cancel and force exit.
- Shortlist and Slots tabs with clear empty, loading and error states that name the reason and the next scan time.
- Settings: capital, mode, and all section 9 parameters.
- Ledger screen with CSV/JSONL export.
- Launcher icon and brand mark: master artwork in `assets_src/spotton_icon_master.png` (pre-flight checked for watermarks and borders), legacy `ic_launcher.png` / `ic_launcher_round.png` plus adaptive `ic_launcher_foreground.png` in all five densities, adaptive XML in `mipmap-anydpi-v26` with `#151B22` background, safe-zone foreground and a monochrome themed layer, and the in-app `ic_spotton_mark` vector in the Session Key Manager header. CI check: `tools/ci/check_launcher_icons.py`.
- Accessibility: 48dp targets, text plus icon in badges, content descriptions for financial figures, font scale to 1.5x, TalkBack labels.

Gate 6: Compose UI tests pass, manual TalkBack and font-scale pass, screens reviewed on device.

### Phase 7 — Hardening & Live Validation (week 7–8)

- Instrumented tests on a real arm64 device: latency, peak RSS under 600 MB, thermal skip behavior, battery gate, weight under 60%.
- **In-place upgrade test (mandatory, also run in Phase 8 before publish):** install release `N`, download the `.onnx` model, populate sample data (paper trade ledger, settings). Then install release `N+1` over it with `adb install -r` (no uninstall) and verify: (a) both APKs are signed with the same release certificate and the install succeeds with no `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, (b) `versionCode` is `N+1` and app data (Room database under `databases/`, ledger, settings under `files/`) is still present and unchanged, (c) the `.onnx` model keeps the same mtime, size and SHA-256 with no `.part` file, so it is reused immediately and 0 bytes are re-downloaded. Script: `tools/release/verify_inplace_upgrade.sh <apk-N> <apk-N+1>`.
- Paper mode soak: several days, ledger export inspected for fee math and P&L correctness.
- Live mode small-capital run with a limited key (spot trade only, no withdrawal): confirm sell/OCO protection survives lock and sleep.
- Recovery drills: kill the process with an open sell order, unlock, verify reconciliation.
- Offline and network-drop behavior with jittered retry.

Gate 7: all NFR measurements recorded, soak and live runs show no capital stuck and no key leak.

### Phase 8 — Release Pipeline & Publication (week 8)

- CI stage 1 static and security scan; stage 2 unit, UI and BDD tests; stage 3 export and parity gate; stage 4 build and sign `arm64-v8a` APK/AAB with the permanent release keystore from GitHub Actions secrets (no debug-key fallback); stage 5 publish on `v*` tag with APK, SHA-256 sums and model manifest.
- Release workflow `.github/workflows/release.yml`: tag must match `versionName` in `version.properties`; the release build fails if signing secrets are missing; `tools/release/verify_release_apk.sh` checks `applicationId`, checks the new `versionCode` is strictly greater than the previous release's `versionCode`, and checks `apksigner verify --print-certs` against `config/release-cert.sha256` before anything is published.
- Release checklist: signed artifact, versionCode bump verified, certificate fingerprint verified, parity status recorded, model manifest pinned, NFR numbers attached, known limits listed.

Gate 8: tag `v1.0.0` builds through all five stages and publishes.

## 5A. Mandatory Constraints

- **Identity and versioning:** Organization = `Daemonlogic`. Android namespace and applicationId = `com.daemonlogic.spotton`. Document version = `1.0`.
- **Capital and dynamic slots:** Paper and Live capital default to `$100.00` and are editable. Concurrent slots come from available capital and each coin's real Binance `minNotional` plus the fee buffer. No hardcoded slot counts and no fixed order sizes such as `$65` or `$5.10`.
- **Binance filters (Phase 0/Phase 5):** Parse and enforce real `/api/v3/exchangeInfo` filters: `NOTIONAL`/`MIN_NOTIONAL`, `LOT_SIZE`/`stepSize`, `PRICE_FILTER`/`tickSize`. Sync clock drift with `/api/v3/time` and size `recvWindow` from that offset.
- **Zero-persistence security (Phase 2):** Session API Key Manager holds keys in ephemeral memory only. Never write keys to disk, database or cloud. `FLAG_SECURE` on the key manager screen. Clear clipboard and in-memory buffers on lock or backgrounding.
- **Integrity gate (Phase 4):** Never use `length:lastModified` shortcuts to skip verification. Verify SHA-256 directly on every mount and activation.

## 5B. In-Place Update & Release Continuity

Every new release installs strictly as an in-place update over the installed app and keeps all app data, Room caches, trade ledgers and the downloaded Chronos-3 Mini ONNX model.

- **Immutable application identity:** `applicationId = "com.daemonlogic.spotton"` in `app/build.gradle.kts` for every release and build flavor. No suffix is ever added to the release ID. The release gate fails if the APK package name differs.
- **Monotonic `versionCode`:** `version.properties` is the single source of truth (`versionCode`, `versionName`). `versionCode` is an integer that increases by at least +1 on every release; `versionName` stays SemVer and matches the Git tag (`v<versionName>`). The release gate compares the new APK's `versionCode` with the previous published APK's `versionCode` and fails unless it is strictly greater.
- **Permanent release signing key:** one RSA-4096 keystore (`keys/spotton-release.jks`, valid until 2054, past 22 October 2033). It is never committed (`.gitignore` blocks `*.jks`, `*.keystore`, `keys/`; CI runs `tools/ci/check_no_signing_keys_committed.sh`). It is stored as GitHub Actions secrets `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`, decoded only inside the release job, and deleted afterwards. Release builds never fall back to debug keys: a release task fails if the signing variables are missing. Before publish, `apksigner verify --print-certs` must match the pinned SHA-256 in `config/release-cert.sha256`.
- **Persistent model and data:** the verified ONNX model lives in app-private `filesDir/models/chronos` through `ModelStore` and `PersistentAppStorage` (never `cacheDir` or `tmp/`). On each mount the existing file is verified by SHA-256 and left untouched when it matches, so an update downloads 0 bytes. A download starts only when the file is missing, is corrupt, or the pinned SHA-256 in `ModelArtifacts` changed. Room databases live in the app-private `databases/` directory. Schema changes use explicit `Migration` / `@AutoMigration`; `fallbackToDestructiveMigration` is banned and checked in CI.
- **Upgrade QA:** Phase 7 and Phase 8 run `tools/release/verify_inplace_upgrade.sh` on a device or emulator: release N (model downloaded, sample data present) -> `adb install -r` release N+1 -> check (a) no `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, (b) data persists, (c) model mtime/size/SHA-256 unchanged and no `.part` file (0 bytes re-downloaded).

## 6. Hard Dependencies

```
Phase 0 spikes ─┬─> Phase 1 skeleton ─┬─> Phase 2 security
                │                     ├─> Phase 3 universe ──┬─> Phase 5 trading engines ──> Phase 7 hardening ──> Phase 8 release
                └─> Phase 4 ML ───────┘                    ├─> Phase 6 screens
                                                            └─> Phase 8 CI stages 3–5
```

- A buy can only be sent after reconciliation passes and the model and parity gate pass.
- Live mode stays off by default until Phase 7 sign-off.

## 7. Test & Verification Map

| Area | Check |
| :--- | :--- |
| Money, sizing, slots | Unit tests with `BigDecimal` edge cases: `tickSize`, `stepSize`, fee deduction, dust |
| State machine and timeouts | BDD scenarios for every Epic 4 scenario |
| Zero persistence | CI scan plus unit test that wipes vault and inspects memory after lock |
| UI copy and parity | Compose UI tests for headers, badges, buttons and kill switch |
| Model and tails | Python parity gate in CI stage 3, plus manifest hash test |
| Reconciliation | Tests with recorded `openOrders` and `account` snapshots |
| NFRs | Device benchmark runs in Phase 7, logged on the diagnostics screen |
| Release identity | `verify_release_apk.sh`: applicationId, versionCode > previous release, pinned certificate SHA-256 |
| Launcher icon | `check_launcher_icons.py`: square non-empty mipmaps of the right size in all five densities, adaptive layers, monochrome layer, manifest wiring, unchanged applicationId; Android Lint clean |
| Updates and model reuse | `ModelStoreTest` (SHA-256 reuse, 0 bytes on match, re-download on change/corruption), `verify_inplace_upgrade.sh` on device |
| Migrations | `check_no_destructive_migration.sh` in CI; explicit migrations with exported schema JSON |

## 8. Risks and Mitigations

| Risk | Impact | Mitigation |
| :--- | :--- | :--- |
| Model artifact or ONNX runtime version not available | Blocks Epic 3 and release | Phase 0 spike first; fall back to a compatible pinned runtime version with a recorded decision |
| INT8 tail error above budget | No release | Mixed-precision export path is built in Phase 4 |
| Real money loss in live tests | Financial | Paper default, small live key without withdrawal, sell/OCO protection, kill switch, reconciliation first |
| Key leak through logs, crash reports or backups | Security | Vault type, no-string logging, backup off, CI scan, `FLAG_SECURE` |
| Binance weight or rate limits | Order failures | Weight tracking, backoff, hourly gate, delta-only sync |
| Device heat or memory over limit | Poor UX, crashes | 2 threads, battery and thermal gates, Phase 7 measurement |
| Scope creep | Late delivery | Section 9 defaults stay settings; new ideas go to a follow-up list |

## 9. Deliverables

1. Signed `com.daemonlogic.spotton` APK and AAB (arm64-v8a).
2. Pinned ONNX model artifact and manifest JSON with SHA-256 and parity status.
3. Export and parity scripts under `tools/export`.
4. Full CI pipeline (stages 1–5) and release notes template.
5. Test suite: unit, BDD, Compose UI, static security check.
6. Device NFR report and live-validation report.

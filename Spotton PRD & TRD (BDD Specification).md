# Spotton — Production-Grade PRD & TRD (BDD Specification)

**Document Version:** 1.0  
**Date:** December 23, 2026  
**Organization:** Daemonlogic  
**Application ID / Package:** `com.daemonlogic.spotton`  
**Status:** Ready for Implementation  
**Platform:** Android (`arm64-v8a`, Kotlin, Jetpack Compose, Material 3)  
**ML Engine:** Chronos-3 Mini (`amazon/chronos-3-mini`, Apache-2.0, ONNX Runtime Android CPU)  
**Exchange:** Binance Spot REST API v3 & User Data Stream WebSocket  

---

## 1. Product Overview & Architecture

### 1.1 Vision
**Spotton**, built by **Daemonlogic**, is a lightweight, on-device, autonomous **Binance Spot buy-low / sell-high slot rotator**. It operates strictly on spot markets (zero liquidation risk), narrows the Binance universe to established, 12-month profitable coins, uses **Chronos-3 Mini** on-device to forecast 60-minute horizon price quantiles and `max`/`min` targets, and enforces deterministic exchange-side exits and fee-net safeguards.

### 1.2 Core Design Pillars
1. **Funnel-Driven Efficiency:** Reduce 400+ pairs → `TRADING` → `≥24m history` → `12m > 0%` → top velocity candidates → dynamically sized concurrent slots computed from available capital and each coin's exact `minNotional` (+ fee/rounding buffer).
2. **Zero-Persistence Credential Security:** Binance API credentials are **never** written to disk, SQLite/Room, EncryptedSharedPreferences, or cloud. They are entered via the **Session API Key Manager** and held strictly in ephemeral RAM only during active foreground/session usage.
3. **On-Device Intelligence, Exchange-Side Waiting:** Heavy scanning runs hourly *only* when free capital can satisfy at least one eligible coin's `minNotional`. Once a buy fills, an exchange-side **Limit Sell / OCO** is immediately posted on Binance's matching engine so open positions remain protected even if the session locks or the phone sleeps.
4. **Deterministic Math Around Probabilistic ML:** Chronos-3 Mini proposes entry/exit prices and `T_buy_eta`, while deterministic `BigDecimal` guards enforce `MIN_NOTIONAL`, `LOT_SIZE`, `PRICE_FILTER`, BNB fee discounts, timeouts, and kill switches.
5. **Tail-Accuracy Verification:** INT8 ONNX exports must pass an automated parity gate against FP32/F16 specifically on `q01`, `q99`, `max`, and `min` before release publication.

### 1.3 High-Level Tech Stack
* **Organization & Namespace:** `Daemonlogic` (`com.daemonlogic.spotton`, with modules `com.daemonlogic.spotton.domain`, `.data`, `.binance`, `.ml`, `.storage`).
* **Language & UI:** Kotlin 2.x, Jetpack Compose, Material 3 (Dark Emerald fintech theme), Coroutines & Flow.
* **Architecture:** Clean Architecture + MVI/MVVM (`:app`, `:core-domain`, `:core-data`, `:core-binance`, `:core-ml`, `:core-storage`).
* **Local Persistence:** Room (SQLite) for universe cache, trade decision ledger, and slot state machine (zero API credentials stored).
* **Ephemeral Session Vault:** In-memory `CharArray` / zeroable holder scoped to the active session lifecycle; cleared immediately on lock, background timeout (per policy), or process termination.
* **Networking:** Ktor or OkHttp + Retrofit (REST) + OkHttp WebSocket (User Data Stream).
* **ML Runtime:** `com.microsoft.onnxruntime:onnxruntime-android:1.31.0` (CPU EP, `intraOpNumThreads = 2`, `ALL_OPT`, `arm64-v8a` only).
* **Background Scheduling:** Android `WorkManager` (daily universe sync, hourly gated scan) + transient Foreground Service when actively managing unlocked pending buys.
* **Precision Math:** `java.math.BigDecimal` everywhere for price, quantity, fee, and notional calculations (zero `Double`/`Float` in order submission paths).

---

## 2. Epic 1: Zero-Persistence Session API Key Manager

### Feature 1.1: Ephemeral In-Memory Binance Credentials
As a **Spotton User**, I want to unlock live trading by entering my Binance API Key and Secret into an ephemeral session manager so that my keys are never persisted to disk, database, or cloud.

#### Scenario 1.1.1: Locked Initial State
* **Given** the user launches Spotton or resumes after the session is cleared
* **When** the **Session API Key Manager** card is rendered
* **Then** the header displays **"SESSION API KEY MANAGER (ZERO PERSISTENCE)"**
* **And** the status badge displays **"LOCKED / NO KEY"**
* **And** the mandate helper text states: *"Mandate: Keys are never saved to disk, database, or cloud. Held in ephemeral memory only during active foreground app usage."*
* **And** two masked/unmasked input fields are shown: **"Binance API Key"** (key icon) and **"Binance API Secret"** (lock icon, password masked)
* **And** the primary CTA button reads **"Unlock In-Memory Trade Session"**.

#### Scenario 1.1.2: Unlocking an Active In-Memory Session
* **Given** the user enters a syntactically valid Binance API Key and Secret
* **When** the user taps **"Unlock In-Memory Trade Session"**
* **Then** Spotton stores the credentials **only in volatile memory** (never written to `SharedPreferences`, `DataStore`, Room, files, Logcat, or crash reports)
* **And** validates connectivity via signed `GET /api/v3/account` (verifying Spot permissions and checking clock drift against `GET /api/v3/time`)
* **And** upon success, updates the badge to **"SESSION UNLOCKED"** and switches the CTA to **"Lock & Wipe Keys"**
* **And** clears the UI text field buffers immediately after handoff to the in-memory vault.

#### Scenario 1.1.3: Automatic Zeroing on Lock / Background / Process Kill
* **Given** an active in-memory trade session is unlocked
* **When** the user taps **"Lock & Wipe Keys"**, moves the app out of active foreground usage (beyond any configured grace window), or the OS terminates the process
* **Then** the in-memory `CharArray` buffers holding the API Key and Secret are overwritten with zeros (`\u0000`) and dereferenced
* **And** any open User Data Stream WebSocket is cleanly closed
* **And** existing profitable `SELL_PENDING` Limit/OCO orders remain safely active on Binance's matching engine
* **And** the badge reverts to **"LOCKED / NO KEY"**.

#### Scenario 1.1.4: Paper Mode Without Keys
* **Given** the user is in **Paper Mode**
* **When** no API keys are entered (`LOCKED / NO KEY`)
* **Then** Spotton operates seamlessly using public Binance market endpoints and simulated capital (default `$100.00`, editable) without requiring the user to unlock a live session.

**Acceptance Criteria:**
- [ ] Static code check / CI test verifies zero references to `SharedPreferences`, `EncryptedSharedPreferences`, `DataStore`, or Room entities for API key/secret fields.
- [ ] `FLAG_SECURE` is enabled while the Session API Key Manager screen is visible to block screenshots/recents preview leaks.
- [ ] Clipboard auto-clear warning or one-tap clear is offered when keys are pasted.

---

## 3. Epic 2: Universe Filtering & Caching

### Feature 2.1: Active, Mature, and Profitable Coin Funnel
As the **Spotton Engine**, I want to filter Binance Spot pairs down to active, mature (`24+ months`), and 12-month profitable coins so that CPU, battery, and API weight remain minimal.

#### Scenario 2.1.1: Daily Exchange Info & Status Sync
* **Given** the local universe cache is older than 24 hours or empty
* **When** the daily universe sync worker executes
* **Then** Spotton calls `GET /api/v3/exchangeInfo`
* **And** retains only symbols where `status == "TRADING"` and `quoteAsset == configuredQuoteAsset` (default `USDT`)
* **And** excludes leveraged tokens (e.g., `UP`, `DOWN`, `BULL`, `BEAR`) and configured stablecoin-to-stablecoin pairs
* **And** stores each symbol's exact `PRICE_FILTER` (`tickSize`), `LOT_SIZE` (`stepSize`, `minQty`), and `NOTIONAL` (`minNotional`) rules in Room.

#### Scenario 2.1.2: 24-Month History Gate
* **Given** a symbol passes the `TRADING` filter
* **When** Spotton evaluates its listing age on initial ingest (or monthly verification)
* **Then** Spotton fetches daily (`1d`) klines
* **And** rejects any symbol with fewer than `730` daily candles
* **And** marks accepted symbols with `isMature24m = true` in Room.

#### Scenario 2.1.3: 12-Month Profitability Delta Gate
* **Given** a symbol has `isMature24m == true`
* **When** the daily candle delta is appended
* **Then** Spotton calculates rolling `1Y` (365-day), `180D`, `90D`, and `30D` return percentages from `close` prices
* **And** excludes any symbol where `return1Y <= 0.0%` (e.g., rejecting coins with `-71.79%` 1-year returns)
* **And** excludes any symbol failing the configurable intermediate health floor (default: `return90D >= -15.0%`).

**Acceptance Criteria:**
- [ ] Daily sync consumes `< 10%` of Binance's 1-minute IP weight limit.
- [ ] Only the latest `1d` delta candle is fetched for already-cached symbols after initial seed.
- [ ] Delisted or halted symbols (`status != "TRADING"`) are removed from the active buy shortlist within 24 hours.

---

## 4. Epic 3: Chronos-3 Mini On-Device ML Pipeline & Tail Verification

### Feature 3.1: First-Install Model Download & Integrity Verification
As a **Spotton User**, I want Chronos-3 Mini downloaded automatically on first install and strictly verified so that inference runs offline and cannot load corrupted weights.

#### Scenario 3.1.1: Atomic Download & SHA-256 Verification
* **Given** the app is launched for the first time and `models/chronos/chronos3-mini-c512-h64-int8.onnx` is not mounted
* **When** the model manager initiates download from the pinned GitHub Release asset
* **Then** it downloads to a temporary `.part` file in app-private external/internal files storage (outside `cacheDir`)
* **And** verifies exact byte size AND exact SHA-256 hash against the pinned manifest
* **And** renames `.part` to the final filename only upon passing both checks
* **And** deletes the `.part` file immediately on network error or hash mismatch.

#### Scenario 3.1.2: Elimination of Stale `length:lastModified` Trust Bug
* **Given** a model file exists on disk from a previous session
* **When** `syncMountedModels()` initializes the ONNX Runtime session
* **Then** Spotton **always** validates SHA-256 (or a versioned manifest hash) rather than trusting `length:lastModified` tokens
* **And** if verification fails, the corrupted file is deleted and queued for re-download.

### Feature 3.2: Full-Capability On-Device Inference Contract
As the **Spotton Scoring Engine**, I want Chronos-3 Mini to output full quantile bounds (`q01`–`q99`) and native horizon `max`/`min` projections with covariate awareness.

#### Scenario 3.2.1: Context Preparation & Preprocessing
* **Given** a shortlisted symbol has recent OHLCV klines
* **When** `Chronos3Adapter.prepare()` builds the input tensor of length `512`
* **Then** interior gaps are linearly interpolated, leading gaps are dropped, trailing gaps carry forward the last close
* **And** series shorter than `512` are left-padded by repeating the first valid observation (never zero-padded)
* **And** raw close prices are passed without caller-side normalization (internal graph normalization).

#### Scenario 3.2.2: Quantile Output Validation & Monotonicity Repair
* **Given** ONNX Runtime returns the quantile tensor (`103` quantile levels `0.001`–`0.999` or configured tail set including `q01`, `q10`, `q50`, `q90`, `q99`, plus `max`/`min` aggregation)
* **When** `Chronos3Adapter` decodes the forecast for horizon steps `1..64`
* **Then** any non-finite (`NaN`/`Infinity`) value throws an exception and excludes that symbol for the current cycle
* **And** crossed quantile bands are repaired per step using a running maximum (`q_i = max(q_i, q_{i-1})`).

### Feature 3.3: INT8 vs. FP32/F16 Tail-Accuracy Gate (Mandatory Release Gate)
As a **Release Engineer**, I want INT8 ONNX exports verified against FP32/F16 specifically on extreme tails (`q01`, `q99`) and horizon `max`/`min` so quantization error cannot produce fee-negative trades.

#### Scenario 3.3.1: Export Parity Verification
* **Given** `tools/export/export_chronos3_onnx.py` generates a quantized `amazon/chronos-3-mini` ONNX model
* **When** the CI parity script evaluates multi-regime Binance historical windows (trend, chop, high-wick volatility)
* **Then** it compares INT8 ONNX outputs against upstream FP32/F16 PyTorch outputs for `q01`, `q99`, `max`, and `min`
* **And** fails the release build if mean/p95 tail error exceeds the configured threshold (e.g., `<= minNetEdgeBps / 2`)
* **And** outputs a mixed-precision export (keeping quantile/projection heads in FP32) if pure INT8 fails the tail gate.

**Acceptance Criteria:**
- [ ] `Qwen3-Embedding-0.6B` text encoder (~1.2 GB) is **excluded/deferred** from the mobile build.
- [ ] No synthetic fallback forecast is generated when the ONNX session is missing or fails.
- [ ] Device-level latency and peak RAM are logged to the diagnostic screen during benchmark runs.

---

## 5. Epic 4: Dynamic Capital, Velocity Ranking & Execution State Machine

### Feature 4.1: Editable Capital & Dynamic Slot Sizing
As a **Spotton User**, I want both Paper and Live modes to default to `$100.00` (editable) and automatically determine how many concurrent slots can run based on available capital and each coin's required `minNotional`.

#### Scenario 4.1.1: Default Capital & Editable Override
* **Given** the user installs Spotton for the first time
* **When** the capital settings are initialized
* **Then** `paperCapital` defaults to `$100.00` and `liveCapital` defaults to `$100.00`
* **And** the user can edit either value at any time via the Settings / Capital Card (validating positive `BigDecimal` input).

#### Scenario 4.1.2: Dynamic Concurrent Slots From `minNotional`
* **Given** `availableQuoteBalance` is `$100.00` (or the user's edited capital cap minus deployed funds)
* **When** Spotton evaluates candidate coin $i$ with exchange filter `minNotional_i`
* **Then** the required per-coin order notional is calculated dynamically as:
  $$\text{RequiredNotional}_i = \text{minNotional}_i \times (1 + \text{FeeAndRoundingBuffer})$$
  (e.g., if `minNotional_i = $5.00`, buffered order is `~$5.25–$5.50`; if `minNotional_i = $10.00`, buffered order is `~$10.50`)
* **And** Spotton opens a slot for candidate $i$ only if `availableQuoteBalance >= RequiredNotional_i`
* **And** the number of concurrent slots scales dynamically without a hardcoded slot count ceiling (unless the user optionally sets a max-slots cap in Settings).

### Feature 4.2: Hourly Gated Scan & 60-Minute Velocity Ranking
#### Scenario 4.2.1: Free-Capital Gate
* **Given** the hourly `WorkManager` trigger fires
* **When** `availableQuoteBalance < min(RequiredNotional)` across all shortlisted coins
* **Then** Spotton skips the full universe inference scan entirely to save battery and prevent thermal throttling.

#### Scenario 4.2.2: Ranking & BTC Regime Gate
* **Given** `availableQuoteBalance` can fund at least one shortlisted coin
* **When** the engine evaluates the cached shortlist
* **Then** it checks the **BTC Regime Gate** first (pauses new buys if BTC is in a sharp breakdown below threshold)
* **And** runs Chronos-3 Mini on remaining candidates to estimate forecasted trough (`min`/`q01`–`q10`), peak (`max`/`q90`–`q99`), and `T_buy_eta`
* **And** discards any coin whose expected upside within 60 minutes does not clear `buyFee + sellFee + minNetEdge`
* **And** ranks valid candidates by fee-adjusted reward-to-risk and velocity (penalizing wide bid-ask spreads).

### Feature 4.3: Deterministic Order Placement & Model-Timed Buy Timeout
#### Scenario 4.3.1: Filter-Compliant Buy Order
* **Given** candidate coin $i$ passes velocity ranking and `availableQuoteBalance >= RequiredNotional_i`
* **When** Spotton prepares the buy order
* **Then** quantity and price are rounded via `BigDecimal` to exact `stepSize` and `tickSize`
* **And** the order is verified to be `>= minNotional_i` even after non-BNB fee deduction
* **And** the order is submitted as `LIMIT_MAKER` (post-only) at the model-selected entry price.

#### Scenario 4.3.2: Model-Predicted Buy Timeout (`T_buy_eta`)
* **Given** a buy order is in state `BUY_PENDING` with predicted fill timestamp `T_buy_eta`
* **When** `currentTime >= T_buy_eta + graceBuffer` and status is still `NEW` or `PARTIALLY_FILLED`
* **Then** Spotton cancels the remaining unfilled buy order via `DELETE /api/v3/order`
* **And** if filled quantity value is `>= minNotional_i`, transitions the slot to `HOLDING` to place the sell order
* **And** if filled quantity value is `< minNotional_i` (dust), logs the dust event and releases the slot to `COOLDOWN`.

#### Scenario 4.3.3: Immediate Exchange-Side Limit Sell / OCO
* **Given** a buy order transitions to `FILLED` (detected via User Data Stream WebSocket or lightweight 15–30s active-order poll)
* **When** Spotton computes the sell price from the model's predicted peak
* **Then** it clamps the sell price to at least:
  $$\text{SellPrice} \ge \text{EntryPrice} \times (1 + \text{BuyFee} + \text{SellFee} + \text{MinNetEdge})$$
* **And** immediately places a `LIMIT` sell (or `OCO` if stop-loss protection is enabled) directly on Binance
* **And** transitions the slot to `SELL_PENDING` and stops aggressive polling for that symbol.

### Feature 4.4: Stuck-Trade Protection & Instant Capital Recycle
#### Scenario 4.4.1: Per-Symbol Cooldown & Recycle
* **Given** a `SELL_PENDING` order fills on Binance
* **When** Spotton receives the fill event
* **Then** it logs realized net P&L (after fees) to the Room trade ledger
* **And** places that symbol in `COOLDOWN` for a configurable duration
* **And** immediately evaluates the next highest-ranked candidate from the cached hourly shortlist without waiting for the next hour mark.

#### Scenario 4.4.2: Max-Hold / Structural Invalidation Exit
* **Given** a slot remains in `SELL_PENDING` beyond `maxHoldHours` or breaches its deterministic invalidation price
* **When** the monitor detects the condition
* **Then** it executes the configured policy (`HOLD`, `NOTIFY_USER`, or `STOP_EXIT`) so a single coin cannot freeze capital indefinitely.

---

## 6. Epic 5: UI/UX & Interaction Design (BDD Specification)

### Feature 5.1: Navigation, Theme & Status Visibility
* **Design System:** Dark emerald/charcoal background (`#0E1713` / `#14201B` surfaces), high-contrast mint accent (`#5FD39E`) for primary actions/positive P&L, amber for pending/cooldown, coral-red for errors/kill switch. Typography follows Material 3 type scale with tabular numerals (`tnum`) for all prices, percentages, and balances.

#### Scenario 5.1.1: Mode Banner & Global Capital Header
* **Given** the user is on the **Dashboard** tab
* **When** the screen loads
* **Then** a prominent persistent top chip displays either **PAPER MODE ($100.00)** or **LIVE MODE ($100.00 — SESSION UNLOCKED / LOCKED)**
* **And** tapping the chip navigates directly to **Settings / Capital & Mode** (or the **Session API Key Manager** when Live Mode is locked).

### Feature 5.2: Dashboard & Dynamic Slot Overview
#### Scenario 5.2.1: Capital & Slot Capacity Card
* **Given** the user has `$100.00` configured capital and `$32.50` deployed across 5 active positions
* **When** the Dashboard renders
* **Then** it displays **Available Capital (`$67.50`)**, **Deployed Capital (`$32.50`)**, **Active Slots (`5`)**, **Estimated Additional Slots (computed dynamically from shortlist `minNotional`)**, and **Realized Net P&L (after fees)**.

#### Scenario 5.2.2: Kill Switch Prominence & Two-Step Confirmation
* **Given** the user is viewing the Dashboard with at least one active order
* **When** the user taps the **Kill Switch** button
* **Then** a modal bottom sheet appears offering:
  1. **Step 1: Pause & Cancel Open Buys** *(keeps profitable Limit Sells live on Binance)*
  2. **Step 2: Emergency Flatten All** *(explicitly gated behind a second confirmation checkbox/slide to cancel sells and market-sell spot holdings)*.

### Feature 5.3: Session API Key Manager Screen (UI Parity)
#### Scenario 5.3.1: Visual & Interaction Fidelity
* **Given** the user opens the **Session API Key Manager**
* **When** no keys are loaded in RAM
* **Then** the card renders:
  * Header: `SESSION API KEY MANAGER (ZERO PERSISTENCE)` + status pill `LOCKED / NO KEY`
  * Mandate copy: *"Mandate: Keys are never saved to disk, database, or cloud. Held in ephemeral memory only during active foreground app usage."*
  * Outlined input `Binance API Key` with leading green key icon and trailing clear button
  * Outlined input `Binance API Secret` with leading green lock icon and trailing show/hide eye toggle (default masked)
  * Full-width pill CTA button `Unlock In-Memory Trade Session` (disabled when either field is blank; shows inline spinner while validating against Binance).

### Feature 5.4: Chronos-3 Model Manager & Parity Badge
#### Scenario 5.4.1: First-Install Download Progress
* **Given** `chronos3-mini-c512-h64-int8.onnx` is downloading on first launch
* **When** the user views the Dashboard banner or **Model Diagnostics** screen
* **Then** Spotton displays a deterministic progress bar (bytes downloaded / total bytes), current phase (`Downloading` → `Verifying SHA-256` → `Ready`), and a retry button if the network drops.

#### Scenario 5.4.2: Verified Model Health Badge
* **Given** the model is mounted and verified
* **When** the user opens **Model Diagnostics**
* **Then** it displays the pinned model name (`Chronos-3 Mini`), artifact size, SHA-256 check status (`VERIFIED`), last inference latency (ms), peak RAM, and the **Tail Parity Status** (`INT8 PASS` or `MIXED-PRECISION`).

### Feature 5.5: Active Slots, Universe Shortlist & Trade Ledger
#### Scenario 5.5.1: Active Slot Detail Sheet
* **Given** a coin is in `BUY_PENDING`, `HOLDING`, `SELL_PENDING`, or `COOLDOWN`
* **When** the user taps the slot row
* **Then** a detail sheet displays:
  * Current state badge, entry price, target sell price, fee-net profit %, and countdown timer to `T_buy_eta` (if `BUY_PENDING`)
  * Chronos-3 forecast mini-summary (`q01`, `q50`, `q99`, `max`, `min`, predicted window)
  * Exchange `minNotional` used for sizing and a manual **"Cancel Order"** / **"Force Exit"** action (with confirmation).

#### Scenario 5.5.2: Empty, Loading, and Error States
* **Given** no coins currently pass the `12m > 0%` + BTC Regime Gate or network is offline
* **When** the user opens the **Shortlist** or **Slots** tab
* **Then** Spotton displays a clear, non-jargon empty state explaining *why* (e.g., *"BTC Regime Gate paused new buys"* or *"No eligible coin cleared fee-net 60m velocity threshold"*) with a timestamp of the next scheduled scan.

### Feature 5.6: Accessibility & Usability Standards
* **Given** a user enables system font scaling (`up to 1.5x`) or TalkBack
* **When** navigating all Spotton screens
* **Then** all interactive touch targets meet `>= 48dp × 48dp`
* **And** status badges combine icon/text with color (never relying solely on green/red hue)
* **And** all financial figures expose clear content descriptions (e.g., *"Available capital 67 dollars and 50 cents"*).

---

## 7. Epic 6: Resilience, Recovery & Security Controls

### Feature 6.1: Crash Recovery & Reconciliation
#### Scenario 6.1.1: Startup / Session Unlock Reconciliation
* **Given** the Android app restarts or the user unlocks a live session
* **When** Spotton initializes live state
* **Then** it syncs clock offset against `GET /api/v3/time`
* **And** fetches `GET /api/v3/openOrders` and `GET /api/v3/account`
* **And** reconciles local Room slot states against Binance ground truth before placing *any* new buy orders.

---

## 8. Non-Functional Requirements (NFRs)

### 8.1 Performance & Thermal Limits
* **Peak CPU/Thermal:** Hourly inference scan runs on `Dispatchers.Default` with `intraOpNumThreads = 2`; skips execution when device battery `< 15%` (unless charging) or thermal status is `SEVERE`+.
* **Memory:** App heap + native ONNX Runtime peak RSS must remain `< 600 MB` on 8 GB+ `arm64-v8a` devices.
* **API Weight:** Maintain `X-MBX-USED-WEIGHT-1M` below `60%` of Binance's IP limit with exponential backoff on HTTP `429` / `418`.

### 8.2 Security & Privacy
* **Zero-Persistence API Keys:** Credentials live strictly in zeroable RAM (`CharArray`); never persisted to disk, Room, `SharedPreferences`, `DataStore`, or cloud backups (`android:allowBackup="false"`).
* **Screen Protection:** `FLAG_SECURE` enabled on the **Session API Key Manager** screen.
* **Zero Telemetry Leak:** All forecasting, ledger logs, and strategy parameters remain local on-device.

### 8.3 Reliability & Observability
* **Trade Decision Ledger:** Every candidate score, Chronos-3 quantile snapshot, entry/exit timestamp, fee paid, and realized net P&L is stored in Room with CSV/JSONL export for future offline calibration/training.
* **Offline Resilience:** Loss of connectivity retries with jittered backoff; open Limit Sell / OCO orders remain safely live on Binance.

### 8.4 CI/CD & Release Pipeline (GitHub Actions)
All pull requests and releases must pass an automated multi-stage pipeline for **`com.daemonlogic.spotton`**:

| Stage | Trigger | Checks & Artifacts |
| :--- | :--- | :--- |
| **1. Static Analysis & Security Scan** | Every PR / push | `ktlintCheck`, `detekt`, Android Lint (`abortOnError = true`), dependency vulnerability scan, and automated check forbidding persistence of API key fields. |
| **2. Unit, UI & BDD Tests** | Every PR / push | JUnit5 + MockK + Cucumber/Kotest BDD scenarios covering `BigDecimal` filter/slot math, `T_buy_eta` timeouts, zero-persistence key clearing, Compose UI tests (Paper/Live header, Session API Key Manager, Kill Switch), and reconciliation. |
| **3. ML Export & Tail Parity Gate** | Release / ML changes | Runs `export_chronos3_onnx.py` → verifies INT8 vs. FP32/F16 error on `q01`, `q99`, `max`, `min` → computes & pins SHA-256 manifest JSON. Fails release if tail error exceeds budget. |
| **4. Android Build & Sign** | Tag / `main` | Compiles `arm64-v8a` release APK/AAB (`applicationId = "com.daemonlogic.spotton"`) via Gradle, injects version code/name, signs via encrypted GitHub Secrets keystore. |
| **5. Release Publication** | Git Tag (`v*`) | Publishes signed APK + SHA-256 checksums + verified ONNX release asset manifest to GitHub Releases. |

---

## 9. Open Configuration Defaults (Editable in App Settings)

| Parameter | Default | Description |
| :--- | :--- | :--- |
| `quoteAsset` | `USDT` | Base investment currency |
| `paperCapital` | `$100.00` | Editable simulated capital for Paper Mode |
| `liveCapital` | `$100.00` | Editable max capital cap Spotton may deploy in Live Mode |
| `slotSizingMode` | `DYNAMIC_MIN_NOTIONAL` | Computes each trade size from coin `minNotional` + fee/rounding buffer |
| `optionalMaxSlots` | `null` *(unlimited)* | Optional user cap on concurrent open slots |
| `minHistoryDays` | `730` | 24-month minimum coin existence |
| `minReturn1Y` | `> 0.0%` | 12-month profitability filter |
| `minReturn90D` | `>= -15.0%` | Intermediate bleed protection |
| `minNetEdge` | `0.25%` | Minimum net profit after round-trip fees |
| `useBnbFees` | `true` | Assume `0.075%` per side when BNB buffer is present (otherwise fetched dynamically) |
| `buyGraceBars` | `2` | Grace candles after `T_buy_eta` before canceling unfilled buy |
| `symbolCooldownHours` | `3` | Cooldown after fill/timeout before re-entering same symbol |
| `paperMode` | `true` | Safe default on first install |

# Changelog

All notable changes to Mindlayer are documented in this file.

The project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [1.0.0-alpha.11] — 2026-12-15

SDK and service version → `1.0.0-alpha.11`.

### Changed

- On-device AI requires at least 8 GB (8,000,000,000 bytes) of Android
  kernel-reported total RAM. Mindlayer keeps chat, OCR, embeddings and
  model prewarming unavailable if the device falls below that floor or
  Android cannot verify its RAM. Chat and OCR readiness report low memory
  so compatible apps can offer their fallback.
- Mindlayer uses EmbeddingGemma 2 Text 270M for on-device text embeddings.
  Update the embedding model from the Models screen when prompted.

### Compatibility

- Starlit Coffee 1.7.0 ships Mindlayer SDK `1.0.0-alpha.10`. This service
  uses the same Binder contract and RAM requirement. Starlit Coffee's
  built-in label recognition and manual entry remain available.
- Apps adopting the new SDK should use matching versions of `shared`,
  `sdk`, `sdk-camerax`, and `sdk-camera-launcher`.
- Apps that store embeddings should regenerate vectors with the new
  `embeddinggemma-2-text-270m` model ID before comparing them. The updated
  runtime reports an unavailable token count as zero.
- Use the code-only debug APK with debug client builds and separately
  installed models. A production Starlit Coffee install connects to
  Mindlayer's production service package.

## [1.0.0-alpha.10] — 2026-10-15

SDK and service version → `1.0.0-alpha.10`. Upgrade all four Maven modules together.

### Added

- Manual tool-result submission through `InferenceHandle.Tools`, with matching
  tool names and rejection of unknown, duplicate or stale call IDs.
- Explicit deferred embedding handles with per-item metadata, result
  acknowledgement, and best-effort cancellation and disposal on close.
- Positive OCR and embedding deadlines, including image loading or durable
  embedding submission and result waiting. An active synchronous OCR Binder
  call completes independently after the SDK wait stops.
- Capability-gated sampler seeds for ephemeral inference sessions. Older
  services reject seeds explicitly; non-null per-request sampling on an
  existing named session fails instead of being silently ignored.

### Fixed

- Camera capture now starts its preview while checking readiness, retains its
  task and SDK connection across activity recreation, rebinds CameraX to the
  current lifecycle, and reports finalization timeouts as failures.
- Completed deferred embedding results survive client disconnects until
  acknowledgement, expiry or quota eviction. Access revocation cancels work,
  purges retained results, and retries interrupted cleanup before reapproval.
  Chat and embedding results have separate per-app quota accounting.
- Cancelled ephemeral inference cleanup no longer waits for reconnection;
  finite embedding deadlines also cover result acknowledgement.
- Android Studio's standard **Generate Signed App Bundle or APK** flow accepts
  wizard-injected signing credentials without requiring `keystore.properties`.
  Direct Gradle release packaging still requires configured signing.

### Changed

- Updated LiteRT-LM from 0.16.1 to 0.17.1 while retaining base LiteRT 2.2.0,
  with Android/build dependency updates and a pinned Gradle distribution hash.
  SDK API dependencies and converter/build dependency pins were corrected.
- Hosted Android instrumentation now runs only on Android 17 / API 37.2, replacing
  the older API 33/34 matrix. Unit-test SDK pins and supported app APIs are unchanged.
- Refreshed canonical SDK examples, migration guidance and the roadmap to
  distinguish implemented functionality from outstanding release qualification.

### Upgrade notes

- Use `shared`, `sdk`, `sdk-camerax` and `sdk-camera-launcher` at the same
  version. The additive sampler-seed capability uses the existing wire contract.
- The GitHub APK is a code-only, debug-signed sideload build; install or retain
  models separately. This alpha does not qualify current ARM64 native camera/
  inference behavior or model-bearing public Play distribution. Model provenance
  and Play delivery checks remain open in `docs/project/ROADMAP.md`.

## [1.0.0-alpha.9] — 2026-10-02

SDK and service version → `1.0.0-alpha.9`. All four Maven modules use this version.

### Added
- SDK session scopes now accept an optional typed inference backend. Clients
  can request CPU and a bounded total context together during cold engine
  initialization, without speculative prewarm. Existing callers and custom
  scopes retain the default behavior; the existing service wire contract is
  sufficient, and already-loaded engines retain their active configuration.

### Changed
- The dashboard now prioritizes service readiness and model setup, with deeper
  diagnostics available through contextual details. Model cards distinguish
  checking, download, installation, and recovery states more clearly.
- LLM prewarming now derives an 8,192-token context from an explicit 76 MiB
  KV-cache budget instead of allocating the device tier's maximum context.
  Speculative no-budget prewarm is skipped on devices with at most 4 GiB RAM
  and under elevated memory pressure. The SDK adds capability-gated
  `prewarmForContext(maxTokens, backend)` for app-directed warmup; a session
  that exceeds a loaded engine's context safely drains and process-restarts
  the `:ml` service with the larger allocation. SDK session/prewarm validation
  now permits 128-32,768 tokens so callers can actually request growth beyond
  the 8K default.
- When every registered client is hidden and no inference or engine
  initialization remains active, Mindlayer now releases EmbeddingGemma and
  PaddleOCR after a 30-second grace. After five hidden minutes the SDK asks the
  service for an atomic idle-disconnect grant, drops its application-context
  binding, and lets the isolated `:ml` process exit so LiteRT-LM native state is
  fully reclaimed. Visibility or a subsequent API call reconnects lazily; old
  SDK/service pairs retain the previous always-bound behavior. Contract version
  is now `1.4.0` and service API version is `11`.
- Queued native work is now ordered by an adaptive, starvation-safe scheduler.
  LLM requests prefer the currently warm conversation, then bounded SDK
  priority and estimated work; a four-request affinity burst cap and 30-second
  age override guarantee progress for other sessions. Embedding retrieval
  queries outrank background document indexing before shorter inputs, and OCR
  orders queued frames by pixel cost while all three engines retain independent
  coexistence. `InferenceRequest.Builder.priority(...)` exposes typed
  `BACKGROUND`, `NORMAL`, `INTERACTIVE`, and `URGENT` intent without bypassing
  quotas or preempting active native work.
- Added a Play-oriented physical-device benchmark that records per-process
  `RssAnon + VmSwap`, file/shared RSS, PSS, native heap, bitmap, graphics,
  DMA-BUF, backend identity, context-growth process replacement, and the TOP →
  FGS → background → cached lifecycle. The model portfolio now also has a
  machine-readable provenance ledger whose strict gate remains intentionally
  blocked until source, conversion, and redistribution evidence is complete.
- **Paired LiteRT stack update:** `litertlm-android` 0.14.0 → 0.16.1 and
  base LiteRT 2.1.5 → 2.2.0. LiteRT-LM 0.16.1 pins LiteRT commit `0ff2811`
  from the 2.2 development line (40 commits before the 2.2.0 tag), making
  2.2.0 the nearest published standalone Maven release. The resolved AARs
  remain free of native-library collisions. On an API 36 x86_64 emulator,
  base LiteRT successfully ran EmbeddingGemma while remaining active through
  LiteRT-LM initialization and two consecutive Gemma vision inferences.
  Real-device GPU/NPU coexistence validation is still required.
- Added handling and regression coverage for LiteRT-LM 0.16.1's new
  `Backend.GOOGLE_TENSOR` API variant.

### Fixed
- Model status checks now leave the checking state after failed or incomplete
  Play Asset Delivery responses, retain useful recovery feedback, and reject
  stale refresh results rather than leaving setup apparently stuck.
- Local diagnostics preserve managed capture after a process restart and offer
  recent logs and reviewed support sharing from the simplified dashboard.
- Android Studio now offers separate first-install/model deployment and app-only
  update flows. Developer deployment handles native ADB stderr correctly and
  keeps already-installed models during code-only updates.
- Worked around upstream LiteRT issue #8474, which still publishes
  `litert:2.2.0` and its required `litert-api:2.2.0` dependency with the same
  Android namespace. AGP's global uniqueness check is relaxed, while the new
  `validateAndroidAarNamespaces` task scans the full release AAR graph and
  fails unless the only duplicate is the exact, byte-identical LiteRT pair.

### Upgrade notes
- Upgrade `shared`, `sdk`, `sdk-camerax`, and `sdk-camera-launcher` together.
  The additive wire contract is `1.4.0` and service API is `11`; new SDK features
  use capability checks with older services. Backend preferences do not replace
  an already-loaded engine's active configuration.
- SDK/shared `1.0.0-alpha.8` were an SDK-only publication from the alpha.7-based
  source branch on 2026-10-01. Alpha.9 is the complete main-based release;
  alpha.8 artifacts remain unchanged and camera modules first advance at alpha.9.
- The GitHub service APK is a code-only, debug-signed build for sideload testing.
  Install or retain models separately. Production Play bundles remain signed and
  built locally; this release does not establish physical-device GPU/NPU memory,
  inference performance, or model-distribution qualification.

## [1.0.0-alpha.7] — 2026-08-16

SDK Maven coordinate → `1.0.0-alpha.7` (`com.adsamcik.mindlayer:sdk:1.0.0-alpha.7`).

### Added
- **Task-aware model readiness.** SDK clients can query a small CHAT/OCR
  readiness snapshot and, when setup is required, request a Mindlayer-owned
  `PendingIntent` that opens the Models screen. Older services degrade to an
  explicit unsupported snapshot through capability gating; custom `Mindlayer`
  implementations inherit the same safe fallback without source changes.
- **Explicit inference cancellation.** `InferenceHandle.cancel()` now offers a
  public, idempotent cancellation path, while abandoning collection of
  `events` automatically requests native cancellation as well.

### Changed
- Contract version `1.1.1` → `1.2.0` for the additive readiness parcelables
  and AIDL methods.
- `ENGINE_BUSY` is now a typed transient engine error, and retry hints may be
  carried by all retryable busy/resource-exhaustion errors.

### Fixed
- Cancelling or timing out the SDK consent bind now unbinds reliably, and all
  service-connection callbacks complete the suspended request at most once.
- Cleaned up every `:app:compileReleaseKotlin` warning:
  - Removed a non-existent `-opt-in=androidx.compose.material3.Material3ExpressiveApi`
    compiler flag (only `ExperimentalMaterial3ExpressiveApi` is real; the other was an
    unresolved no-op).
  - Migrated `mediumTopAppBarColors` → `topAppBarColors` (Recent Logs, Session Detail,
    Session History top bars) and both dashboard `ListItem`s to the non-deprecated
    trailing-`content`-lambda overload (Status screen).
  - Removed a dead `?: COOL_POLICY` Elvis fallback in `InferenceOrchestrator`
    (`currentPolicy.value` is non-nullable) and a redundant `else` branch on an already-
    exhaustive `when` in `EngineManager`.
  - Removed an unnecessary safe call in `OcrSessionManager` (the compiler had already
    proven `recognitionDispatcher` non-null at that point).
  - Made `AllowlistStore`'s reentrant-lock-depth counter consistently null-defensive
    (`fileLockDepth.get() ?: 0`) across all five read sites instead of only two,
    matching the file's own established pattern.
  - Replaced `ConsentChallengeStore`'s `optString(key, null)` (passing a null literal to
    a Java-typed non-null parameter) with the behaviorally identical `opt(key)?.toString()`.
  - Suppressed the unavoidable `Bundle.get(key)` deprecation in `DeferredStore` (there is
    no typed replacement for "read whatever primitive type is stored here").
- `versionCodeFor` (root `build.gradle.kts`) now reserves a 500-slot band per
  `MAJOR.MINOR.PATCH` for prereleases (`alpha` 0-165, `beta` 166-331, `rc`
  332-497, stable always 999), instead of one flat 0-99 counter shared by
  every kind. Previously, moving from e.g. `1.0.0-alpha.6` to `1.0.0-beta.1`
  would have *decreased* the derived `versionCode` (Play rejects that);
  kind-based bands guarantee any `beta` outranks any `alpha` of the same
  core version, and any `rc` outranks any `beta`, regardless of each kind's
  own counter. No release has crossed a prerelease-kind boundary yet, so no
  already-shipped `versionCode` is affected.
- Fixed `--configuration-cache` failing to store for `:app:bundleRelease`
  ("cannot serialize Gradle script object references"). The AAB asset-pack
  name check that ran as an inline `doLast` on `bundleRelease` called a
  top-level function/property of `app/build.gradle.kts`, which implicitly
  captured an unserializable reference to the build script itself. The
  check now runs entirely from the task's own `inputs` (same pattern
  already used by the other release validators in this file) inside the
  pre-existing `validateReleaseBundleAssetPackNames` task, wired via
  `finalizedBy` instead of being duplicated inline.

## [1.0.0-alpha.6] — 2026-07-19

SDK Maven coordinate → `1.0.0-alpha.6` (`com.adsamcik.mindlayer:sdk:1.0.0-alpha.6`).

No SDK API changes in this release — model delivery, build tooling, and
release/store-listing fixes only.

### Added
- **On-demand model delivery via Google Play Asset Delivery.** Chat (Gemma),
  Embeddings, and OCR (PaddleOCR) models are now delivered through standard
  on-demand Play Asset Delivery packs instead of shipping bundled in the app.
  Includes verified materialization, crash-safe install/remove lifecycle
  control that stays generation-safe across manager instances, typed delivery
  issues, freshness checks, and evidence-aware runtime status. The dashboard's
  Models screen was reworked to surface truthful readiness/action state for
  long-running pack operations. Beta AI Delivery is excluded from release
  artifacts and the Gemma pack identity is pinned stable across the rollout.

### Fixed
- **Local release builds now default to the standardized `.models` cache**
  when no explicit model cache is configured, and always refresh staged
  release assets from the selected cache so integrity manifests can never
  describe stale same-size binaries.
- **PaddleOCR placeholder SHA-256 hashes replaced with real integrity values**
  for the det/rec/cls/dict model files.
- Removed a redundant non-null assertion in the PaddleOCR backend
  (`cooldownRecord` was already checked before use).
- Gradle Kotlin DSL "Problems" panel cleanup in `:app`: renamed two
  SCREAMING_SNAKE_CASE build-script properties to camelCase, suppressed AGP's
  `androidResources.localeFilters` `@Incubating` warning, and removed a
  redundant `androidTestImplementation(project(":sdk"))` declaration.

### Changed
- **Extracted shared Gradle config into `build-logic` convention plugins**
  (`mindlayer.android.library[.published]`, `mindlayer.android.application`,
  `mindlayer.jvm.library`, `mindlayer.assetpack`), removing ~271 duplicated
  lines across module build scripts. Publication metadata now comes from a
  small `mindlayerPublish { }` extension. No behavior change: publication
  names, CI task names, and the release model/ABI validators are unchanged.
- **Lint** `32.2.1` → `32.3.0`. (AGP and LiteRT were each trialed at a newer
  version during this cycle — `9.3.0-rc02` and `2.1.6` respectively — and
  reverted before release; both remain at `9.2.1` / `2.1.5`, unchanged from
  `1.0.0-alpha.5`.)
- **SQLCipher** (`sqlcipher-android`) `4.15.0` → `4.17.0`.
- Enabled `org.gradle.tooling.parallel` for faster Gradle sync (9.4+).
- Polished the Google Play store listing copy and screenshots, and aligned
  listing claims (data retention, auth fallback) with actual runtime behavior.
- Routine dependency bumps: BouncyCastle (`bcprov`/`bcpkix-jdk18on`)
  `1.81.1` → `1.85`, `softprops/action-gh-release`, the Compose Material3 /
  Kotlin-stack dependency groups, and other GitHub Actions.

## [1.0.0-alpha.5] — 2026-07-14

SDK Maven coordinate → `1.0.0-alpha.5` (`com.adsamcik.mindlayer:sdk:1.0.0-alpha.5`).

### Fixed
- **SDK encrypted-history recovery after Keystore key loss.** When a debug
  install retains its wrapped history-key file but Android has removed the
  corresponding Keystore alias, the SDK now removes only the unrecoverable
  encrypted history database and regenerates a fresh key instead of crashing
  the host application. Authentication failures of a present wrapped key remain
  fail-closed and are not reset.

### Changed
- Contract version `1.1.0` → `1.1.1` for the wire-invisible SDK persistence
  fix.

## [1.0.0-alpha.4] — 2026-07-13

SDK Maven coordinate → `1.0.0-alpha.4` (`com.adsamcik.mindlayer:sdk:1.0.0-alpha.4`).

No SDK API changes in this release — engine-reliability and native
packaging fixes only.

### Fixed
- **Multi-turn native crash (`liblitertlm_jni.so` SIGSEGV) root-caused and
  fixed.** `ServiceBinder.prewarm(backend)` hardcoded `maxTokens=4096` when
  triggering the first engine init; `EngineManager.initializeLocked` has a
  fast path that returns an already-initialized `Engine` unchanged, silently
  discarding any later session's real `maxTokens` request. `prewarm()` /
  `prewarmAndAwait()` now compute the same memory-derived ceiling
  `SessionManager.createSession` already uses, instead of a hardcoded value,
  plus a defense-in-depth warning log if this class of mismatch recurs.
- **Stale `libLiteRt.so` / `libLiteRtClGlAccelerator.so` jniLibs override
  removed.** The override (committed to deterministically resolve a
  packaging collision between litertlm 0.13.1's bundled native libs and
  base `litert:2.1.5`'s own copies) went stale and became actively harmful
  once litertlm was bumped to 0.14.0: 0.14.0 no longer bundles either file
  at all, so the stale 0.13.1-vintage override was silently shadowing
  `litert:2.1.5`'s own genuine `libLiteRt.so` for its real consumer
  (`liblitert_jni.so`, backing Mindlayer's own PaddleOCR/embedding
  backends) — meaning OCR/embeddings were being served a mismatched-build
  native library. The override files are deleted; a new
  `validateNoLiteRtNativeLibCollision` Gradle task now fails the build
  loudly and early if the two AARs ever bundle a same-named native library
  again, replacing the previous silent `pickFirsts` resolution. See
  `docs/architecture/LITERT_COEXISTENCE.md`.

### Changed
- **`litertlm-android` 0.13.1 → 0.14.0.** Builds and passes the full
  `:app`/`:sdk` unit test suite; no API changes on our side.
- Routine dependency bumps: `io.netty` (`netty-buffer`, `netty-transport`,
  `netty-resolver`, `netty-transport-native-unix-common`,
  `netty-codec-http`) and GitHub Actions.

## [1.0.0-alpha.3] — 2026-07-06

SDK Maven coordinate → `1.0.0-alpha.3` (`com.adsamcik.mindlayer:sdk:1.0.0-alpha.3`).

### Added
- **Public structured-output DSL: `SessionScope.jsonOutput { }`.** Apps can now
  enum-/type-constrain a session without hand-building the
  `extraContextJson` `structured_output` envelope string. Usable from both
  `openSession { jsonOutput { schema(...) } }` and
  `infer { ephemeralSession { jsonOutput { schema(...) } } }`. It configures the
  same public `JsonOutputBuilder` the internal `SessionConfigBuilder.jsonOutput { }`
  uses (single-sourced wire shape via `JsonOutputBuilder.build()`) and merges the
  `{"structured_output":{schema,strategy,max_retries,validation_depth}}` envelope
  into `extraContextJson` without clobbering other keys.

### Changed (breaking — SDK v1, approved)
- **`SessionScope.toolsJson` / `SessionScope.extraContextJson` are now abstract**
  interface members (previously `var`s with no-op default getters/setters). This
  makes the contract honest and lets the new default `jsonOutput { }` reliably
  capture into `extraContextJson`. The only in-tree implementer
  (`CapturedSessionScope`) already backed both with real fields, so no behaviour
  changed for `openSession { }` / `infer { ephemeralSession { } }` callers. Any
  external type that *implements* `SessionScope` directly must now provide both
  properties. Before/after:
  ```kotlin
  // before — no-op defaults, an external `object : SessionScope { }` compiled
  //          without implementing these (and silently dropped writes):
  interface SessionScope { var extraContextJson: String? get() = null; set(_) {} }
  // after — abstract; implementers must back it (all first-party ones already do):
  interface SessionScope { var extraContextJson: String? }
  ```
- **`JsonOutputBuilder.validation(depth)` renamed to `validationDepth(depth)`** to
  match the field name and read cleanly in the DSL
  (`jsonOutput { … validationDepth(JsonValidationDepth.SHALLOW) }`). No in-tree
  call sites existed.

### Changed
- **`targetSdk` 36 → 37 (Android 17 / API 37).** `:app` and the
  `samples/ocr-driver` sample now target API 37; `compileSdk` was already 37.
  Audited against the API-37 behaviour changes with no code impact: the app
  has no native `System.load()` dynamic-code-loading (only `loadLibrary` of
  APK-bundled `litert`/`sqlcipher`), no `MessageQueue` reflection, no
  orientation-locked or non-resizable activities (so the large-screen
  orientation/resizability restrictions are no-ops), and no
  network/local-network/SMS/contacts/WebView/background-audio surfaces. The
  on-device `static final`-via-reflection restriction does not affect the
  host-JVM unit tests.

### Fixed
- **`infer { outputJson(schema) }` / `extractJson(...)` now enforce the schema.**
  The public structured-output path built an `OutputMode.Json` that was never
  consumed, so the schema was silently dropped and the service never ran
  `enum`/`type`/`required` validation. The ephemeral-session builder now
  materialises `OutputMode.Json` into the same `{"structured_output":{…}}`
  envelope that `SessionConfigBuilder.jsonOutput { }` already emits (reusing
  `JsonOutputBuilder` so the wire shape stays single-sourced), merged into
  `extraContextJson` without clobbering caller-supplied keys. The service's
  generate → validate → retry → fail-closed path now runs for these entry
  points. `awaitJson()`'s lenient client-side parse is unchanged; schema
  enforcement is server-side.

## [1.0.0-alpha.2] — 2026-06-13

Finalizes the v1 SDK surface by removing **every** remaining `@Deprecated`
carry-over method. The canonical builder API (`infer`/`ocr`/`ocrSession`/`embed`)
and its helpers are now the *only* inference / OCR / embedding entry points, and
were first enriched into a strict superset so nothing reachable via the removed
methods is lost. App `versionName` → `1.0.0-alpha.2` / `versionCode 5`; SDK Maven
coordinate → `1.0.0-alpha02`. See `docs/sdk/SDK_V1_MIGRATION.md` for the full map.

### Removed (breaking)
- **Embeddings:** `embedOne`, `embedMany(configs)`, `embedMany(texts,…)`,
  `embed(text)`, `embed(config)`, `embedBatch`, `embedBatchLarge`.
- **OCR:** `ocrRealtime(profile,…)`, `ocrRealtime(config)`, `ocrAsync`
  (plus the previously-removed `ocrImage` / `ocrSession(profile/config)` aliases).
- **Inference / sessions:** `createSession`, `chat(sessionId,text)`,
  `chatWithImage`, `chatWithAudio`, `chatWithMedia`, `inferRealtime`,
  `inferAsync`, `inferTools`, `chat(text)`, `chat(text,image)`, `chatOnce`,
  `chatWithImageOnce`, `chatWithAudioOnce`, `chatTextFlow`, `chatFullTextFlow`,
  `generate`, `generateWithImage`, `generateWithAudio`, and the no-arg
  `awaitConnected()` (use `awaitConnected(timeout)`).

### Added (canonical superset — so the removals lose nothing)
- **Embeddings:** `EmbeddingItem` + `EmbeddingRequest.Builder.text(…)` gain
  `modelId` / `outputDim` / `normalize`; `EmbeddingResultItem` gains `dim`,
  `modelId`, `tokenCount`, `truncated`, `backend`, `durationMs`.
- **OCR:** `Metrics` gains `ocrDurationMs` / `llmDurationMs` / `backend`;
  `OcrLine` gains `boundingBoxQuad` (rotated quad) + `orientationDegrees`; new
  `OcrExtractedField` + `OcrResult.extractionFields`; `OcrHandle.MultiFrame`
  gains a raw Y-plane `pushFrame(…)` overload and `state()`.
- **Inference / sessions:** canonical `infer { }` now streams token-by-token
  (ephemeral sessions are created, streamed, and destroyed automatically) and
  accepts tool sessions; `SessionScope` gains `toolsJson` and `extraContextJson`.
- **Automatic tool-call loop.** `infer { outputTools(...); onToolCall(handler) }`
  runs the full tool loop on the SDK side: each streamed `InferenceEvent.ToolCall`
  is answered by invoking the handler and submitting its result, and the service's
  continuation tokens stream on the same request — callers no longer drive
  `submitToolResult` manually. A throwing handler cancels the inference and
  terminates the stream with a `TOOL_HANDLER_FAILED` error frame.

### Changed (breaking — approved)
- `:sdk-camerax` `OcrImageAnalyzer` constructor now takes
  `OcrHandle.MultiFrame` (was the concrete `OcrSession`).
- `:sdk-camera-launcher` `OcrCaptureResult.Async` now carries the canonical
  result as `fullJson` / `extractionJson` + timing primitives (was a
  `Parcelable`-bearing `OcrImageResult`), because canonical `OcrResult` holds a
  non-`Parcelable` `JsonObject`.

## [1.0.0-alpha.1] — 2026-06-07

First `1.0.0` alpha of the **app** — its `versionName` (previously `0.3.0`,
`versionCode 3`) is bumped to `1.0.0-alpha.1` / `versionCode 4` to join the
SDK's already-declared 1.0.0-alpha line below. On-device chat, embeddings, and
OCR are all production-ready and the service ships its first Play-track build.

### Added
- **Local model-cache release wiring.** Local release builds source the three
  on-device AI models from a flat cache (`MINDLAYER_MODEL_CACHE` /
  `-Pmindlayer.modelCache`) and auto-derive their pinned SHA-256, instead of
  hand-copied files and seven manual `-P*Sha256` flags. CI's explicit
  `-P*Sha256` still take precedence. See `docs/project/RELEASE.md`.
- **Play store assets** under `store-assets/` (framed screenshots + listing
  text + Data Safety answers) and a GitHub Pages privacy policy at
  <https://adsamcik.github.io/Mindlayer/privacy.html>.

### Fixed
- **Consent screen readability.** `ConsentActivity` wrapped its content with no
  `Surface`, so text rendered dark-on-dark and unreadable; it now wraps in a
  `Surface` and applies window insets (`enableEdgeToEdge()` +
  `safeDrawingPadding()`). Security invariants (opaque, `FLAG_SECURE`,
  overlay-hiding, no intent-filter) are unchanged.

### Changed (breaking — SDK v1)
- **SDK v1 API surface finalized.** Canonical builders `infer { }`, `ocr { }`,
  and `openSession { }` are now implemented (previously stubs that threw).
  Terminals `awaitText()` / `awaitJson()` / `awaitToolCalls()` on
  `InferenceHandle` are functional.
- **`InferenceEvent` merged/renamed.** The old `MindlayerEvent` stream type is
  removed in favour of the single `sealed class InferenceEvent`
  (`Started` / `TextDelta` / `ToolCall` / `Metrics` / `Error` / `Done`).
- **Deprecated cancellation API removed.** Public `InferenceHandle.cancel()` and
  `isCancelled` are gone; teardown is handled internally
  (`Conversation.close()` / session lifecycle).
- **`prewarm()` and `getEngineInfo()` promoted onto the `Mindlayer`
  interface** so they are reachable from the value returned by `connect()`.

### Notes
- See `docs/sdk/SDK_V1_MIGRATION.md` for the full migration guide and the list of
  intentional alpha deviations (eager `infer` bridge, dropped `seed`,
  no tool-calling via `infer { }`, OCR bbox denormalization).

## [Unreleased]

### Added
- **`scripts/dev-install.{ps1,sh}`** — one-shot wrapper that builds
  a code-only debug APK (AI Asset Packs excluded), `adb install -r`s
  it (preserving `externalFilesDir`), and pushes only the missing
  model files via the existing `tools/dev-models/push-models.{ps1,sh}`.
  Replaces the manual three-step loop that several agents and devs
  kept getting wrong — see the "On-device install + AI Pack delivery"
  section in `.github/copilot-instructions.md` for the forbidden
  moves it prevents (`adb install -r app-debug.apk` without a model
  push, `adb uninstall` wiping ~3 GB of pushed models, etc.).

  - `push-models.{ps1,sh}` now skip already-pushed files when the
    remote size matches the local cache; pass `--force` / `-Force`
    to override. The default behaviour saves the ~30-second Gemma
    re-push on every iteration.

- **Gemma 4 audio contract surfaced.** New `GemmaAudioSpec` in `:shared`
  documents the audio frontend constants (16 kHz mono float32, 32 ms
  frames, 30 s per-clip cap, 25 tok/s budget) sourced directly from
  Google's [Gemma audio capabilities page](https://ai.google.dev/gemma/docs/capabilities/audio).
  Cross-references in `app/.../engine/ContextBudget.kt` now forward to
  the shared constants so token math has one source of truth.
- **Canonical ASR helper.** `Mindlayer.transcribe(audio, language)`
  (no caller-supplied prompt) uses Google's recommended ASR prompt
  via the new `com.adsamcik.mindlayer.sdk.GemmaAudioPrompts` builder.
  Existing `transcribe(prompt, audio)` is unchanged for callers who
  want general-purpose audio understanding.
- **`FEATURE_AUDIO_INPUT` capability flag** (`"audio_input"`)
  advertised by `MindlayerMlService`. SDKs can probe it via
  `ServiceCapabilities.supports(FEATURE_AUDIO_INPUT)` before issuing
  audio inferences. Documented in `docs/architecture/AIDL_STABILITY.md` and
  `docs/engine/AUDIO.md`.
- **`docs/engine/AUDIO.md`** — single-page reference for the audio surface:
  supported MIME types, limits, quick-start code, and the explicit
  "not yet supported" list (multi-audio prompts, ≥30 s clips,
  specialized translation helper).
- **Gemma 4 thinking mode** — opt-in surface that exposes the model's
  internal reasoning trace alongside the user-visible answer. See
  [docs/engine/THINKING.md](docs/engine/THINKING.md) for the full architecture and
  usage guide.

  - **SDK:** new `enableThinking()` builder hook on both
    `ConversationBuilder` (high-level DSL) and `SessionConfigBuilder`
    (low-level), new `InferenceEvent.ThoughtDelta` sealed subtype, new
    Flow operators `thoughtDeltas()` and `answerOnly()`.
  - **Service:** when `extraContextJson.thinking = { "enable": true }`,
    the LiteRT-LM `ConversationConfig` is built with a `thought`
    channel and the Gemma `<|think|>` system marker is prepended. The
    pipe negotiates `mindlayer.stream.v3` so the reader can decode the
    new `THOUGHT_DELTA` / `THOUGHT_DELTA_BATCH` events.
  - **Capability:** advertised via the new
    `ServiceCapabilities.FEATURE_THINKING_MODE` flag. Old SDKs / old
    services silently degrade — the opt-in JSON is ignored and the
    stream stays on v1/v2 without any thought events emitted.
  - **Multi-turn:** thoughts are routed away from the user-visible
    answer at the LiteRT-LM channel level and never enter the SDK's
    history database. They DO currently remain in the model's KV
    cache across user turns (LiteRT-LM 0.12.0 default) — see the
    "KV-cache caveat" in [docs/engine/THINKING.md](docs/engine/THINKING.md) for the
    follow-up plan; callers with long thinking-enabled conversations
    should recycle sessions to keep the working context fresh.
- **`docs/project/ROADMAP.md`** — single source of truth for outstanding work
  across Phases 6-8 (device-gated `IS_PRODUCTION_READY` flip criteria,
  real model artifact pipeline, ICDAR2015 numeric validation harness,
  Phase 7 product polish backlog, Phase 8 speculative items).
  Cross-linked from `README.md`.

### Changed
- **`IpcInputValidator` audio duration cap tightened** from 60 minutes
  to `GemmaAudioSpec.MAX_DURATION_MS` (30 s) — matches Gemma 4's
  documented per-clip maximum. Applies to both
  `validateAudioTransfer(AudioTransfer)` and the multi-part
  `validateAudioPart(MediaPart)` path. Callers with longer recordings
  must chunk client-side; the engine would have silently truncated
  above 30 s anyway.

### Fixed
- **`MediaTransfer` SharedMemory path on targetSdk 30+** — `fromBitmap` /
  `fromAudioBytes` previously used reflection to call the hidden non-SDK
  method `SharedMemory.getFileDescriptor()`, which Android's hidden-API
  enforcement denies for apps targeting SDK 30 or later. The denial threw
  silently inside the SDK and aborted every vision/audio inference call.
  Replaced the reflection with a public Parcelable round-trip
  (`shm.writeToParcel` → `parcel.readFileDescriptor`) that produces an
  independent `ParcelFileDescriptor` with no hidden-API access. Wire format
  on the AIDL boundary is unchanged; `SharedMemoryPool.reconstructSharedMemory`
  on the service side continues to work as-is. Added an instrumented
  regression test (`MediaTransferInstrumentedTest`) covering both image and
  audio paths with a full round-trip through SharedMemory reconstruction.

### Added
- **Structured output DSL** — `SessionConfigBuilder.jsonOutput { ... }` wraps
  the existing `extraContextJson` structured-output contract with a typed,
  discoverable API. Supports `PromptAndValidate` (default) and `ToolRouting`
  strategies. Zero-risk opt-in: services that predate the structured-output
  feature ignore the envelope and degrade to unstructured generation. See
  `JsonOutputBuilder` KDoc for usage.
- **Launcher icon** — adaptive icon (foreground + background + monochrome)
  with a stylized "M" glyph on the Indigo40 brand background.
- **Release signing wiring** — `app/build.gradle.kts` reads a local
  `keystore.properties` to drive the `release` signingConfig; releases are
  produced unsigned when the keystore is absent (CI fallback).
- **R8 / resource shrinking** on release builds, with comprehensive keep
  rules in `app/proguard-rules.pro` (AIDL, Room, SQLCipher, kotlinx.serialization,
  Parcelables, LiteRT-LM JNI) and consumer rules in `sdk/consumer-rules.pro`
  and `shared/consumer-rules.pro` for downstream apps.
- **Backup / data-extraction rules** — `allowBackup=false` with XML fallback
  policies that exclude the encrypted logs DB, shared prefs, and files from
  cloud backup + device transfer.
- **App theme** — `Theme.Mindlayer` declared in `res/values/themes.xml`,
  replacing the platform theme override on `MainActivity`.
- `docs/project/RELEASE.md` — complete local build + sign + upload flow for Play.
- `keystore.properties.example` template (gitignored real file).

### CI
- `.gitignore` now excludes `keystore.properties`.

### Tests
- Added instrumented androidTest coverage for DbKeyProvider (:app, :sdk) and
  EncryptedDbWiring (:sdk). Closes #1.
- Added `JsonOutputBuilderTest` covering schema parsing, strategy wire
  format, validation failures, and `extraContext` merge semantics.

### CI
- Added emulator-backed `instrumented-tests` job running
  `connectedDebugAndroidTest` on API 33.

## [0.3.0] — 2026-04-18

### Added
- **Multi-model registry** (`ModelRegistry`, `ModelInfo`) — discovers `.litertlm`
  models from `filesDir`, external storage, cache, `/data/local/tmp`, and Play
  AI-Pack assets; auto-selects the largest as default. Per-session model
  override supported via `SessionConfig`.
- **Caller security layer** — `AllowlistStore` (cross-process JSON + `FileLock`),
  `CallerVerifier` (signing-cert SHA-256 pinning), `RateLimiter` (token-bucket,
  default 60 RPM per UID).
- **Encrypted log database** — SQLCipher-backed Room DB protected by an
  AndroidKeystore-wrapped 32-byte passphrase via `DbKeyProvider` (app + sdk).
  Fail-closed if Keystore is unavailable.
- **Conversation-first SDK API** — `Conversation`, `ConversationConfig`,
  `ConversationSummary`, `HistoryStore`. 14-day default expiration with
  override; conversation history viewing and pruning.
- **Dashboard expansion** — Recent Logs screen, Session History screen,
  Session Detail screen with chat-bubble user/model rendering, Allowed Apps
  card, branded Material 3 theme, system bar insets, pull-to-refresh, thermal
  / memory / status / test cards, GPU failure observability.
- **Thermal → backend switch feedback loop** wired end-to-end.
- **AIDL changes** — `IMindlayerService` extended for multi-model selection
  and security/allowlist surface.

### Changed
- `EngineManager`, `SessionManager`, `InferenceOrchestrator`, `ServiceBinder`
  significantly reworked for multi-model + security pipeline.
- Logging tooling now logs user prompts and model responses for session
  detail playback.

### Fixed
- Room migration conflict that crashed SDK consumers.
- `ServiceBinder` handling of blank `modelId` / zero `sizeBytes`.
- Memory pre-flight check restored; backend removed from consumer API
  surface.

### Tests / Quality
- Test count: **825 → 850** (+25 unit tests).
- New: `ModelRegistryTest`, `RecentLogsViewModelTest`,
  `SessionHistoryViewModelTest`, `SessionDetailViewModelTest`,
  `AllowlistStoreTest`, `CallerVerifierTest`, `RateLimiterTest`,
  `ConversationTest`, `EncryptedDbWiringTest`,
  `SessionDiagnosticsFormattingTest`.
- Compiler warnings cleared across `:app` main and test sources, and `:sdk`
  test sources.

### Known gaps
- `DbKeyProvider` (app + sdk) and SQLCipher wiring rely on AndroidKeystore /
  native libraries unavailable on JVM/Robolectric. Instrumented (`androidTest`)
  coverage tracked as a follow-up.

## [0.2.0] — 2026-03

### Added
- `prewarm()` on the SDK + AIDL interface.
- One-shot convenience methods on `Mindlayer`.
- `InferenceHandle` for chat methods.
- Multi-model design-review fixes (P0–P5).

### Fixed
- `TurnDao` atomic `nextSeq` race condition.

## [0.1.1] — 2026-02

### Fixed
- Flaky CI tests: increased timeouts, added cleanup delay.
- Remaining flaky cleanup-verify failure in CI.

### Added
- Unix `gradlew` script for CI.
- GitHub Actions CI/CD pipelines.
- Automated SDK publishing to GitHub Packages from git tags.

## [0.1.0] — 2026-02

Initial release.
- Mindlayer on-device LLM service (Gemma 4 E2B via LiteRT-LM).
- 3-plane hybrid IPC: AIDL/Binder + SharedMemory + ParcelFileDescriptor pipe.
- Foreground service with `specialUse`; `START_NOT_STICKY`.
- 4-band thermal controller (COOL → WARM → HOT → CRITICAL).
- Backend fallback: GPU → CPU; NPU when available.
- Structured `MindlayerLog` wrapper with request/session ID prefixing.
- Initial test suite (757 tests).

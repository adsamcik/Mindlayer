# Mindlayer agent instructions

## Scope and product standard

This file governs the service app, shared wire contracts, SDK, optional camera
modules, models and delivery, samples, and release work. Read the owning code,
tests, and relevant [project documentation](docs/README.md) before changing a
contract. Use the scoped notes in [`.github/instructions`](.github/instructions)
where they match current implementation and this file. Historical design notes
are context. If prose, comments, and behavior disagree, trace the behavior that
actually ships and report the discrepancy. A deficiency in the implementation
does not relax a privacy, security, or reliability requirement.

Make private on-device intelligence feel like a dependable Android system
capability. Users should see which app is asking, what action is needed, whether
their task can proceed, and how to recover. Developers should get one predictable
integration path, safe defaults, typed outcomes, and clear resource ownership.
Keep setup proportional to the requested task. Keep manual functionality usable
when intelligence is optional. Prefer deterministic operations for validation,
known rules, and extraction or matching that they can do reliably. Choose
defaults in the service. Expose an advanced control only for a recurring,
material decision the system cannot make reliably.

## Current architecture and capability claims

| Area | Evidence and interpretation |
| --- | --- |
| Service | [`:app`](app) provides the dashboard and consent UI in the main process. `MindlayerMlService` owns inference in `:ml`. The exported service is reachable by Binder. Binding establishes neither consent nor engine readiness. |
| Contracts | [`:sdk`](sdk) owns all AIDL declarations and the Kotlin consumer facade. [`:shared`](shared) holds shared Parcelable and pipe protocol types. The app consumes the SDK's generated Binder stubs. |
| Chat and multimodal | Gemma 4 E2B via LiteRT-LM. The SDK exposes streaming inference and owned sessions. Negotiate features such as structured output, tool results, sampler seeds and single-clip audio. Current request limits allow at most one image and one audio attachment, subject to the effective budget. Multi-image, multi-audio and upstream model context figures cannot be assumed from the transport or model name. See [audio limits](docs/engine/AUDIO.md) and [SDK usage](docs/sdk/SDK_INTEGRATION.md). |
| OCR | PaddleOCR PP-OCRv5 via base LiteRT. One-shot and multi-frame OCR are implemented and feature flags are enabled. The service advertises the corresponding operational capabilities when the OCR engine is ready. [`:sdk-camerax`](sdk-camerax) is an optional frame analyzer. [`:sdk-camera-launcher`](sdk-camera-launcher) is an optional Activity Result capture flow. |
| Embeddings | EmbeddingGemma 2 Text 270M via LiteRT-LM. The capability is conditional on the enabled feature and a usable registered model. An advertised model, its dimensions, and transport limits describe the request contract. Check actual completion or engine health separately. Text embedding is supported. Direct image-to-vector embedding is outside the current contract. |
| Readiness | Keep service install, bind/liveness, consent, download/extraction, integrity verification, engine initialization, and operation availability distinct. `getCapabilities()` negotiates features and limits. `getModelReadiness()` reports a chat/OCR snapshot when supported. It is neither a download-progress feed nor a readiness report for embeddings. Use typed errors and fresh state after service or model changes. |
| Model delivery | [`gemma_model`](gemma_model) and [`gemma_model_part_2`](gemma_model_part_2) carry Gemma fragments. [`gemma_embed_model`](gemma_embed_model) carries the EmbeddingGemma 2 container with its embedded tokenizer. [`paddleocr_model`](paddleocr_model) carries OCR assets. Play-managed delivery is conditional on distribution, storage, and delivery state. Debug sideload and mock engines are development paths. |
| Evidence | [`samples/sdk-consumer-smoke`](samples/sdk-consumer-smoke) compiles against the public SDK surface. [`samples/ocr-driver`](samples/ocr-driver) can exercise service integration and fixtures. Neither by itself qualifies current ARM64 inference, GPU/NPU coexistence, or Play delivery. Model-portfolio experiments and additional runtime/process designs remain proposals until implemented and qualified. |

Use the effective capability and limits for the actual service version, model,
backend, device and request. Do not upgrade a feature's status based on an API
signature, a production flag, successful binding, a mounted pack, or a benchmark
from another release. Verify the current catalog and implementation when changing
these facts.

## Native product experience

Material 3 Expressive is mandatory for Mindlayer-owned user-facing Android
surfaces, including consent, readiness, model availability, management,
diagnostics, and the optional camera launcher. Use the shared Compose theme
and expressive motion scheme where the module owns Compose UI. Follow the same
hierarchy and interaction conventions at platform or dependency-owned surfaces.
Keep the inference service, wire types, and core SDK free of Compose, camera UI,
and other unnecessary UI dependencies. See the official
[Material 3 Compose guidance](https://developer.android.com/develop/ui/compose/designsystems/material3).

- Put the user's task and next action ahead of runtime controls, metrics, or
  build details. Explain missing assets, low storage, denied consent, a busy
  service, an unsupported feature, and a failed initialization with distinct
  outcomes. Show percentages only for measured progress. Give stalls and
  unknown progress truthful status and a bounded path to cancel, retry, or
  continue without the feature. The readiness snapshot maps idle and initializing
  to the same state. Require separate evidence before claiming work is active.
- Present Mindlayer's identity and the verified requesting app clearly in consent.
  Explain what granting access allows, what happens on denial, and where to
  revoke it. Make dismissing or denying easy. Place certificate and installation
  detail within reach without burying the decision. Never substitute a consumer
  imitation for Mindlayer's consent screen or prompt repeatedly on reconnect.
- Use responsive, interruptible springs for spatial changes and preserve continuity
  and stable targets. Respect system animation settings and provide a clear,
  immediate reduced-motion state. Motion must never imply inference, progress,
  or success beyond what the service reports.
- Verify accessible names and state announcements, focus and keyboard order,
  TalkBack, color-independent status, contrast, comfortable touch targets,
  large text, light and dark themes, and relevant insets and window sizes.
  Preserve selections, input, drafts and useful partial results through failure
  where the caller's policy permits. Put technical diagnostics behind details.

## Privacy, consent, and isolation

- Inference stays on-device. Mindlayer app and libraries must introduce no
  Internet or network-state permissions, application-owned download clients,
  network delegation, telemetry, remote crash uploads, or cloud fallback.
  Check merged manifests and transitive dependencies for the affected variants.
  Standard on-demand Play Asset Delivery delegates the transfer of model
  artifacts to Google Play. It is neither a content path nor a grant for
  Mindlayer to connect to the network. A consumer's own privileges confer
  no authority on the SDK to use them. Keep debug mock and consent bypass hooks
  out of production artifacts. Test the real production authorization path.
- Default deny at Binder ingress. Resolve caller identity from the Binder UID
  before clearing it or dispatching. Require an unambiguous live package and
  current signer match pinned by SHA-256 to the user's approval. For multiple
  signers preserve the canonical signer-set fingerprint. Ignore claimed
  identities supplied in IPC or Activity extras. Keep approval, rate limits,
  client registration, and ownership checks at the service boundary. Keep
  production caller budgets uniform. Recheck authorization at resource handoff
  and across async work where revocation can race completion. Reject ambiguous
  or stale identities and expose no cross-caller existence or diagnostic details.
- Preserve the bounded pre-consent challenge and coarse, separately rate-limited
  `ping()` exceptions. The current consent flow uses a Mindlayer-minted immutable
  PendingIntent targeting a non-exported Activity, with an expiring, single-use,
  authenticated Binder-issued nonce that survives the transient SDK binding.
  Challenge lookup/completion and administrative operations remain self-UID only.
  Preserve live signer re-verification at the grant, biometric/device
  authentication where required by the flow, obscured-touch and overlay
  protections, denial scopes, and the dashboard revoke/unblock path. Protect
  cross-process authorization state with private, authenticated, atomic
  storage and locking. Require a new explicit approval on signer change.
- Revocation must fence new work and late results, invalidate access to existing
  work, and cancel/release affected sessions, transfers, streams and results.
  Preserve durable cleanup retry when interruption prevents complete purge.
  Handle revocation, completion and reapproval races without inheriting stale
  work, including UID reassignment. Service revocation cannot erase a consumer's
  own saved data. Make that boundary clear when relevant.
- Use allowlisted metadata and sanitized error labels through `MindlayerLog`,
  `LogRepository`, and `MindlayerDiagnostics`. Room provides local dashboard
  metrics. Tracebox provides bounded local diagnostics with distinct main and
  `:ml` roles and native capture disabled. Preserve least disclosure and explicit
  review before user-initiated sharing. Raw prompts, model responses, tool/schema
  contents, OCR text, vectors, images and audio are forbidden in logs, crash
  reports, notifications, traces, and exports. Filter untrusted exception text,
  fields and identifiers before recording anything. Test actual stored/exported
  payloads. Keep request metrics scoped to their owner or Mindlayer administration.

### Content lifetime

Ordinary service inference keeps working context only for the operation or
live session. Release it on cancellation and teardown. Preserve bounded private
request-scoped media staging for the native path, including encryption of staged
media, minimal plaintext lifetime when needed by the decoder, and startup
cleanup. Never convert staging into history.

The SDK's caller-owned encrypted local history defaults to
`HistoryPolicy.METADATA_ONLY`. Content, system prompt, and tool context require
an explicit caller-selected policy such as `FULL_CONTENT` with appropriate user
disclosure, retention and deletion. Respect ephemeral sessions and the
process-shared client's selected history policy. Replay is bounded
reconstruction of eligible text history in a new service session. Native state,
unretained media or context, an interrupted response, and tool side effects
cannot be assumed to survive. Do not turn on content retention to conceal
a recovery failure or silently rerun tools. See
[SDK history and cleanup](docs/sdk/SDK_INTEGRATION.md#lifecycle-history-and-cleanup).

The existing service-owned deferred delivery store is a narrow exception for
returning results. It holds bounded encrypted deferred chat results and
embedding results for the owning caller. Preserve explicit deferred handle
semantics and the SDK's documented internal embedding transport fallback,
including deadline paths, quotas, cancellation, acknowledgement, expiry
(the current default is 24 hours), eviction, and revoked-access purge.
A durable result can outlive disconnection. On initialization, the service
marks work interrupted by service death as failed.
Keep deferred contents out of diagnostics and ordinary service history. Any
expansion of persisted content, purpose, retention, or access requires explicit
product authorization and privacy review.

## IPC, SDK, and runtime internals

- Follow the [AIDL stability policy](docs/architecture/AIDL_STABILITY.md).
  Append methods and negotiate new features. Preserve existing transaction
  order, Parcelable layouts, error meanings, and frame semantics. Version new
  shapes and update the service, shared types, SDK readers, writers, fixtures,
  and relevant samples together. Keep compatible old/new pairs working or provide
  an explicit, actionable incompatibility outcome. Keep runtime types and
  process details out of the public API.
- Validate every untrusted parcel field and descriptor before native allocation
  or processing. Bound text, media, frame lengths, dimensions, schemas, queue
  depth, concurrent work, output, retention and waits. Preserve SharedMemory
  ownership and length checks for bulk data, platform fallbacks such as the
  API 26 embedding lane, bounded pipe framing and backpressure, typed errors,
  and a single terminal outcome observable by the SDK. Premature EOF,
  partial frames, invalid payloads and binder death cannot become success.
- Use structured concurrency and propagate cancellation through SDK, Binder
  and native work. Where supported use native cancellation (`cancelProcess()`
  for LiteRT-LM) and close blocked I/O. Account for handles, file descriptors,
  mappings, media files, jobs, callbacks, warm/native sessions, and foreground
  service references exactly once, including failure during partial acquisition,
  duplicate close, owner death, eviction and revocation. Preserve independent
  ownership and pressure limits for concurrent callers. Keep foreground
  promotion tied to active eligible work and release it when that work ends.
- Reuse a process-scoped `Mindlayer.shared` client and one consent flow for
  ordinary consumers. Use a separately owned client only for a real lifecycle
  or policy need. Keep blocking work off the UI thread and keep Binder-thread
  waits short and bounded. Use finite workflow budgets and cancellable request
  scopes. An SDK overload permitting an infinite wait does not justify an
  unbounded user flow. A terminal or revoked request must never turn into an
  automatic consent loop or repeated native request.
- Reconnect with bounded backoff, renegotiate capabilities and distinguish
  status refresh, retry of an idempotent operation, explicit resubmission,
  and opted-in session reconstruction. Never silently restart a partially
  delivered stream or repeat a consequential tool action. Treat unknown
  outcome as unknown. Keep tools and saved-data decisions in the caller,
  with input/output validation and explicit authority for side effects.
- Keep production on the current LiteRT family. The pinned pair at this review
  is LiteRT-LM 0.20.1 and base LiteRT 2.4.1. A second competing production
  runtime requires an explicit architecture decision and qualification. Keep
  accelerator decisions, warm-conversation ownership, scheduling, memory and
  thermal policy in the runtime layer.
  Apply resource caps and measured device policies to prewarm, context,
  concurrency, loading, eviction and reinitialization. Handle missing thermal
  signals conservatively. Don't swap delegates mid-stream. Treat backend hints
  as preferences under the shared engine and report the effective backend and
  any fallback where it matters. Keep native crashes isolated from the dashboard
  and consumers, and avoid crash/reinitialization loops.
- A runtime, model, or process boundary change needs a concrete consumer benefit
  against the simplest existing path and a proposed removal or rollback path.
  Compare task accuracy and failure behavior, cold/warm latency, peak/steady
  memory, thermal/battery cost, package size, compatible devices, coexistence,
  license, and maintenance burden. Require native evidence before promoting a
  route or making quantitative claims. Verify ABI, namespace, JNI and native
  library collisions, packaging and mixed workloads. Do not mask collisions
  with packaging order or `pickFirst`. Keep conversion-only frameworks and
  benchmark-only engines out of production. See
  [LiteRT coexistence](docs/architecture/LITERT_COEXISTENCE.md).

### Consumer and camera changes

Use [the integration guide](docs/sdk/SDK_INTEGRATION.md) and the SDK-only sample.
Keep camera capabilities optional. The CameraX analyzer owns closing every
`ImageProxy` and stopping optional sensor/coroutine work on teardown. Bound
frame submission and handle busy ACKs without queue growth. The launcher owns
its Activity Result, camera-permission and capture lifecycle. Release camera,
analyzer, stream, and result resources on denial, cancel, error and exit.
Distinguish Android camera permission from authorization to use Mindlayer.

StarlitCoffee's checked-out alpha.10 integration uses shared connection and
consent, readiness checks, and an OCR-to-structured-extraction flow that must
preserve review and manual entry. Preserve bounded scan cancellation, actionable
recovery, and user-entered corrections. Riposte's accessible source pins an
older SDK coordinate and uses a shared availability wrapper for OCR and text
embeddings. Treat it as compatibility evidence to check, not proof of a
compatible latest pairing. Keep search and editing usable when inference fails.
For persisted embeddings, verify model identity/version, dimension and task
compatibility before comparing or reindexing. Keep vectors local and avoid
silently mixing incompatible indexes. A new consumer must exercise absent,
denied, outdated, unready, busy, revoked and disconnected states alongside
the successful path.

## Models, builds, and release evidence

- Preserve standard on-demand Play packs and debug-only sideload separation.
  Preflight disk for download plus private reconstruction and working files.
  Verify every required artifact against trusted SHA-256 metadata before use.
  For split Gemma verify both fragments and the reconstructed artifact.
  Use private storage, cross-process coordination, staged verification and
  atomic replacement. Handle cancellation, disk-full, interrupted extraction,
  corruption, removal, and version changes without exposing a partial model
  or deleting known-good data unnecessarily. The two packs are an
  application-level split of one model. Keep model availability truthful
  from delivery through engine readiness.
- Use the Gradle wrapper, JDK 21 for Gradle, JDK 25 for app JVM tests
  (required by LiteRT-LM 0.20.1), and the repository's Java targets, SDK
  levels, and version catalog. Authoritative settings are
  [build conventions](build-logic/src/main/kotlin/Mindlayer.kt),
  [the version catalog](gradle/libs.versions.toml), and
  [CI workflows](.github/workflows). Do not change them to make a check pass.
  Preserve offline lint, R8, native/package guards and dependency restrictions.
  Keep Tracebox's pinned managed restart repair and provenance until a verified
  replacement passes restart, quota and report checks. See
  [Tracebox integration evidence](third_party/tracebox/README.md).
- Follow [release instructions](docs/project/RELEASE.md) and the actual
  [publish workflow](.github/workflows/publish.yml). Prepare a matching dated
  changelog/version and qualify the exact main-based tag. Code-only releases
  publish matching shared, SDK and both camera artifacts plus a code-only debug
  APK. Keep SDK artifact versions aligned. Model-bearing Play releases require
  separate qualification, local signing, correct upload/app-signing identities,
  protected keys, verified signed bundle, and Play-managed install, upgrade and
  recovery evidence. Treat conditional CI bundle jobs as packaging evidence.
  Base Play disclosures on audited data flows and resolve stale release prose
  before upload. Never publish unsigned diagnostic output or assume release
  permission from an implementation request.
- Preserve repository licensing, runtime dependency license restrictions,
  notices and model redistribution evidence. Complete the
  [model provenance ledger](docs/models/model-artifact-provenance.json) with
  immutable sources, artifact hashes and sizes, licensing and redistribution,
  and tokenizer/chat-template identity. For an unchanged official published
  binary, record and verify the publisher receipt at its immutable revision,
  including its digest, size and license. Record available export evidence
  and disclose unknown publisher details; Mindlayer's own conversions and
  delivery transformations require verified toolchain, commands,
  quantization and calibration records.
  Keep `validate-model-provenance.ps1 -RequireComplete` and `releaseReady`
  tied to these provenance requirements. Native ARM64 smoke of the current pair
  and accelerator/coexistence evidence are still open. Public Play delivery
  remains unqualified. The [roadmap](docs/project/ROADMAP.md) tracks these
  separately from code-only release readiness.

## Verification and change review

Use the smallest checks that prove the changed behavior and run the applicable
repository gates. Inspect relevant unit, Robolectric, SDK consumer compile,
custom lint and instrumented tests before adding fixtures. For security-sensitive
changes require a regression test that fails against the unsafe behavior and
reference the existing finding ID where applicable. Test the affected paths,
including hostile or ambiguous callers, signer changes, replayed/expired consent,
revocation races, deadlines, cancellations, process/client death, concurrent
requests, broken pipes/backpressure, memory and thermal pressure, corrupt or
interrupted assets, and cross-owner leaks. Use real Binder, native and delivery
checks where simulations cannot establish the contract. Run UI changes through
success, denial, wait, failure and recovery using realistic content.

Label evidence as compile/packaging, fixture/mock, Android instrumentation,
physical native inference, or Play delivery. Report skips and missing assets.
Measure real-device quality, latency, memory, backend, thermal and battery as
relevant before making quantitative claims. State model/runtime/device versions,
workload and scope. Older CPU runs, emulator results, flags and empty or skipped
model tests cannot close current native or distribution gaps. Coordinate shared
device access and hold the emulator claim for the full session. Use the
[developer scripts](scripts) to preserve sideloaded assets. Keep heavy corpus
and conversion workloads off the shared workstation unless authorized.

Mindlayer AI integration and validation require a physical device or emulator
with at least 8 GB (8,000,000,000 bytes) of Android kernel-reported total RAM.
Exclude targets below this floor or without a reliable reading. Debug and mock
service modes follow the same floor. Standalone unit tests and structural
checks that do not exercise AI integration can still run.

Use these questions in the affected change review:

- **Adding a runtime or model:** Which existing consumer task improves, how
  does it degrade safely, and what evidence justifies the added cost? Can the
  proposal preserve the offline, compatibility, coexistence and delivery gates?
- **Changing consent:** Can an untrusted caller obtain privilege, learn more
  than the pre-consent contract allows, or keep work after revocation? Verify
  actual merged exports, signer binding, durable denial and cleanup behavior.
- **Integrating another app:** Can it ship with one lifecycle-owned client,
  consume negotiated capabilities, retain only intentionally selected content,
  preserve manual use, and handle old or missing service versions?
- **Handling service failure:** Does the caller see a bounded, truthful
  outcome? Check that native work and resources stop, drafts survive where
  appropriate, and retry, replay or acknowledgement cannot duplicate effects.

Stop release or feature promotion for weakened privacy or authorization,
unbounded work, ambiguous outcomes, or unsupported capability claims.
Acknowledge gaps directly and update the owning guidance when the underlying
contract or qualification changes. The current manifest and Binder contracts
supersede older consent branch notices, export comments and first-party
permission guidance. Use the current build and workflow files for toolchain
and CI behavior. Apply the delivery, diagnostics and deferred-content rules
above when older documents imply install-time packs, prompt logging, or a
complete ban on durable result delivery.

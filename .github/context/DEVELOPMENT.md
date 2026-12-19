<!-- context-init:version:3.1.0 -->
<!-- context-init:managed -->

# Mindlayer Development Guide

## Prerequisites

| Tool | Version | Notes |
|---|---|---|
| JDK | 21 (Gradle), 25 (app JVM tests), 17 (Android bytecode) | `compileOptions { sourceCompatibility/targetCompatibility = VERSION_17 }` and `kotlin { jvmTarget = JVM_17 }` |
| Android SDK | `compileSdk 37`, `minSdk 26`, `targetSdk 37` | `compileSdk 37` required by Compose BOM 2026.05.01 alpha (1.12.0-alpha03 / material3 1.5.0-alpha20); `targetSdk 37` = Android 17 / API 37 |
| Gradle | wrapper-managed (`gradlew`) | Plugin: AGP 9.2.1 |
| Kotlin | 2.3.21 (KSP 2.3.8) | `kotlin.code.style=official` |
| Compose | BOM 2026.04.01, Material3 1.5.0-alpha18 | |
| LiteRT-LM | 0.12.0 (`com.google.ai.edge.litertlm:litertlm-android`) + LiteRT 2.1.5 | |
| Model files | Gemma `.litertlm`, EmbeddingGemma `.tflite` + tokenizer, PaddleOCR PP-OCRv5 assets | **NOT in git.** Delivered through standard on-demand PAD packs or staged manually for development. |
| Emulator/device | API 26+, GPU recommended (Vulkan/OpenCL); Robolectric covers `:test` | Native libs `libvndksupport.so`, `libOpenCL.so` declared `required="false"`. |

## Common Commands

```bash
# Build everything (debug)
./gradlew assembleDebug

# Build only the service APK
./gradlew :app:assembleDebug

# Unit tests across all modules
./gradlew :app:testDebugUnitTest :sdk:testDebugUnitTest :shared:testDebugUnitTest

# A single test class
./gradlew :app:testDebugUnitTest --tests "*AllowlistStoreTest*"

# Authorization stack tests
./gradlew :app:testDebugUnitTest --tests "*Allowlist*" --tests "*CallerVerifier*" --tests "*ServiceBinder*"

# Lint (matches CI)
./gradlew lintDebug

# Instrumented tests (needs an emulator/device on `adb`)
./gradlew :app:connectedDebugAndroidTest :sdk:connectedDebugAndroidTest

# Signed release AAB (Android Studio signing wizard, or keystore.properties
# for this direct Gradle command; both require the model cache)
./gradlew :app:bundleRelease --no-configuration-cache
```

## Running on a device / emulator

The model is ~2.4 GB and is **not** committed. For development push it manually:

```bash
adb push gemma-4-E2B-it.litertlm /data/local/tmp/
adb shell "run-as com.adsamcik.mindlayer.debug cp /data/local/tmp/gemma-4-E2B-it.litertlm files/"
adb shell am start -n com.adsamcik.mindlayer.debug/com.adsamcik.mindlayer.service.ui.MainActivity
```

(Note the `.debug` `applicationIdSuffix` — debug builds end in `…mindlayer.debug`.)

For Play Store builds users download each model family independently from the
dashboard. Standard PAD packs are `:gemma_model` + `:gemma_model_part_2`,
`:gemma_embed_model`, and `:paddleocr_model` — see `docs/project/RELEASE.md`.

## Environment / properties

| Property | Where | Purpose | Default |
|---|---|---|---|
| `GITHUB_OWNER` | `~/.gradle/gradle.properties` or env | GitHub Packages publish/consume identity | `OWNER` (sentinel — fails publishing) |
| `GITHUB_TOKEN` | env or gradle property | GitHub Packages auth (needs `read:packages` to consume, `write:packages` to publish) | empty |
| `GITHUB_REPO` | gradle property | Publish target repo | `Mindlayer` |
| `publishVersion` | `-PpublishVersion=X.Y.Z` or CI from `v*` tag | SDK/shared artifact version | `0.1.0` |
| `keystore.properties` | repo root (gitignored) | Optional direct-Gradle release signing — see `docs/project/RELEASE.md`; Android Studio injects wizard credentials instead | absent → direct release packaging fails |

## Java toolchains for JVM tests

Gradle uses Java 21 and Android bytecode targets Java 17. LiteRT-LM 0.20.1
ships Java 25 class files (version 69), so `:app` JVM tests explicitly
select a Java 25 launcher. The CI and publish test jobs install both JDKs.
Gradle discovers the test JDK through its toolchain detection or
`JAVA_HOME_25_X64`.

The configured ParallelGC and 2 GB test-worker heap preserve the workaround
for earlier Robolectric G1 marking crashes. Run the entire unit-test suite
before pushing a change to the Java configuration.

## CI overview (`.github/workflows/ci.yml`)

| Job | Trigger | What it does |
|---|---|---|
| `build-and-test` | every push/PR to `main` | `assembleDebug` + `testDebugUnitTest`, uploads HTML + JUnit XML reports. |
| `instrumented-tests` | every push/PR | Spins up `reactivecircus/android-emulator-runner` AVD api-33, runs `connectedDebugAndroidTest` for `:app` and `:sdk`. |
| `lint` | every push/PR | `./gradlew lintDebug`, uploads HTML reports. Lint fatal set: `NewApi`, `MissingTranslation`. `InlinedApi` is intentionally **not** fatal (always-safe behind `SDK_INT` checks). |
| `validate-release-shas` | disabled | Reserved for a future authenticated direct-Play-upload pipeline. |
| `build-bundle` | disabled | Hosted runners do not hold the private multi-GB model payload or upload key. |

There is also `.github/workflows/publish.yml` for SDK/shared artifact publishing on `v*` tags.

Dependabot is enabled for Gradle and GitHub Actions; PRs land regularly.

## Releasing

Production builds are signed locally — see `docs/project/RELEASE.md` for the keystore and model-cache flow. Quick summary:

1. Populate the flat `.models` cache (or set `MINDLAYER_MODEL_CACHE`).
2. Use Android Studio's **Build > Generate Signed App Bundle or APK** wizard, or create `keystore.properties` for direct Gradle signing.
3. The wizard writes to its selected destination; direct `./gradlew :app:bundleRelease --no-configuration-cache` writes `app/build/outputs/bundle/release/app-release.aab`.
4. Upload to Play Console with all four on-demand asset packs.
5. Upload the signed AAB directly to Play Console, then tag `vX.Y.Z` to publish the SDK and code-only debug APK.

R8/proguard rules: `app/proguard-rules.pro`, `sdk/consumer-rules.pro`, `shared/consumer-rules.pro`.

## Troubleshooting

| Symptom | Likely cause | Fix |
|---|---|---|
| `CONSENT_REQUIRED` / `MindlayerErrorCode.CONSENT_REQUIRED` (`6005`) | First real AIDL call from an app without an approved `(pkg, signingCertSha256)` consent row. | Launch the consent-Intent flow: call `requestConsentChallenge()` directly or use `MindlayerConsent.requestConsent(context)`, then have the user approve the Mindlayer prompt. There is no dashboard **Approve** button and no `seedIfEmpty`. |
| `BadParcelableException` / method-not-found at runtime when calling AIDL | A stale build, or an old SDK consumer compiled against a different `IMindlayerService` revision. | Rebuild against the current `:sdk` AIDL (the single source of truth in `sdk/src/main/aidl/`). `:app` has no AIDL of its own to drift. |
| Robolectric tests SIGSEGV (`G1SATBMarkQueueSet::filter`) | Earlier JVM G1 marking crash in test workers. | Preserve the ParallelGC and heap settings in `app/build.gradle.kts`. |
| `IllegalStateException: SQLCipher not loaded` | First boot after install, native lib missing. | Code already guards with `try { System.loadLibrary("sqlcipher") } catch (_: UnsatisfiedLinkError) { }`. Ensure `libs.sqlcipher.android` is on the classpath. |
| Engine init never returns | Backend-fallback chain is exhausted (NPU → GPU → CPU). | Check `EngineManager.lastGpuFailureReason`. Inspect `adb logcat -s "Mindlayer.EngineManager:D"`. |
| Model not found | `gemma-4-E2B-it.litertlm` missing in delivered private storage or a debug sideload directory. | Download Chat & vision from the dashboard Models tab, or use the dev sideload workflow. |
| `bindService` fails / returns null binding | Service package, action, or installation issue. The v0.10 service has no custom bind permission. | Verify Mindlayer is installed/enabled and the client uses the SDK's service intent. If binding succeeds but calls fail, handle `CONSENT_REQUIRED` via the consent-Intent flow. |
| `Rate limit exceeded` from an approved caller | Client UID is exceeding the shared 60 RPM budget. | Throttle the caller, or increase `RateLimiter` defaults if the product policy needs widening. |

## Useful logcat filters

```bash
# All Mindlayer logs (debug+)
adb logcat -s "Mindlayer.*:D"

# Just one component
adb logcat -s "Mindlayer.InferenceOrchestrator:D"

# Capture full structured trace for one request
adb logcat -s "Mindlayer.*:D" | grep "req=req-12345"
```

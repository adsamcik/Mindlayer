# Dev model sideload

Mindlayer ships three on-device AI model families via **standard Google Play
Asset Delivery 2.3.0 on-demand packs** (`:gemma_model` +
`:gemma_model_part_2`, `:gemma_embed_model`, `:paddleocr_model`). Google Play
does the one-time delivery; Mindlayer itself has no network permission. Gemma
is split and reconstructed by this application, not by LiteRT-LM. Production
delivery must be tested through an internal Play track or bundletool local
testing. This document remains strictly about the distinct sideload-only dev
workflow.
In development it's painful: every `installDebug` shoves multi-GB of
unchanged model bytes over USB.

This document describes the **dev-only** sideload path. Build a tiny
code-only APK, push the heavy model files separately via `adb`, and
iterate normally.

> **Scope.** This is a developer-iteration aid. It does not ship to
> users, does not alter production integrity gates, and does not
> bypass any privacy invariant. See [Security note](#security-note).

## TL;DR

The standard, gitignored cache location is **`<repo-root>/.models`**
(flat layout, see [Recommended cache layout](#recommended-cache-layout)).
Drop your model files there once and every script below picks it up
automatically — no environment variable required.

If you don't want to think about it, use the wrapper:

```powershell
# Windows PowerShell — full loop in one command
# (assumes .models/ at the repo root is already populated)
.\scripts\dev-install.ps1
```

```bash
# macOS / Linux
./scripts/dev-install.sh
```

### Android Studio (Windows)

The repository includes three shared run configurations in `.run/`:

- **Mindlayer - Deploy app + all models** builds and installs the code-only
  debug APK, then deploys all three model families from `.models`.
- **Mindlayer - Deploy all models only** skips the build and APK install and
  refreshes missing or size-mismatched model files on an already-installed
  debug app.
- **Mindlayer - Update app only** builds and reinstalls the code-only APK with
  `-SkipModels`. It preserves models already on the device and does not scan,
  hash, or transfer any model files.

Use **Deploy app + all models** once for each new device, then **Update app
only** for everyday code changes. Run **Deploy all models only** when you
change models or need to restore missing files. The combined deployment also
skips size-matched transfers, but still verifies the local cache; the app-only
configuration skips that work entirely.

Choose the configuration in Android Studio's Run dropdown. These Windows
configurations use the Shell Script runner and Windows PowerShell 5.1.
Equivalent terminal commands are:

```powershell
.\scripts\dev-install.ps1                  # first setup
.\scripts\dev-install.ps1 -SkipModels      # subsequent code updates
.\scripts\dev-install.ps1 -SkipBuild -SkipInstall  # model updates only
```

The Shell Script runner does not inherit Android Studio's device selection.
Keep only the intended device connected when running these configurations.
The scripts use `adb`'s sole
connected device automatically; if multiple devices are attached, copy the
configuration and add `-Device <serial>` to **Script options**. Android Studio's
SDK from `local.properties` is used automatically when `adb` is not on PATH.

If your cache lives elsewhere (e.g. shared across multiple repo
checkouts), point `$env:MINDLAYER_MODEL_CACHE` / `MINDLAYER_MODEL_CACHE`
at it instead — it always takes priority over `.models`:

```powershell
$env:MINDLAYER_MODEL_CACHE = 'D:\mindlayer-models'
.\scripts\dev-install.ps1
```

```bash
export MINDLAYER_MODEL_CACHE=/data/mindlayer-models
./scripts/dev-install.sh
```

`scripts/dev-install` builds a code-only APK (no AI packs), runs
`adb install -r` (which preserves the app's `externalFilesDir` and
the models you've already pushed), and then runs `push-models` for
any model file that's missing or size-mismatched. Subsequent runs
skip the multi-GB push when the device is already current. See
`.github/copilot-instructions.md` § "On-device install + AI Pack
delivery" for the **forbidden moves** (`adb install -r app-debug.apk`
without a model push; `adb uninstall com.adsamcik.mindlayer.debug`
which wipes ~3 GB of pushed models) and why they break dev iteration.

If you want to drive the steps manually:

```powershell
# One-time per machine, only if you're NOT using the default
# <repo-root>\.models cache location:
$env:MINDLAYER_MODEL_CACHE = 'D:\mindlayer-models'

# Install a code-only debug APK FIRST so the script can detect the
# service package and target its externalFilesDir.
.\gradlew.bat :app:installDebug `
    "-Pmindlayer.bundleGemma=false" `
    "-Pmindlayer.bundleEmbeddings=false" `
    "-Pmindlayer.bundlePaddleocr=false"

# THEN push all three model groups to the service's externalFilesDir.
.\tools\dev-models\push-models.ps1 -All
```

That's the loop. The service finds the sideloaded files in
`/sdcard/Android/data/com.adsamcik.mindlayer.debug/files/`
(or `…/com.adsamcik.mindlayer/files/` for a release-flavour
build) at startup, on debuggable builds only, and loads them with
`Origin.EXTERNAL_FILES`.

> **Order matters.** Install the APK first. On Android 12+ the
> script's legacy `/data/local/tmp/` fallback path is effectively
> dead (see [Why externalFilesDir, not /data/local/tmp/](#why-externalfilesdir-not-datalocaltmp)
> below), so pushing before install no longer works.

## How sideload works

Each model registry under
`app/src/main/kotlin/com/adsamcik/mindlayer/service/engine/` scans
the service's `getExternalFilesDir(null)` on debuggable builds. The
push script targets the same directory:

| Registry | Filename pattern | Canonical filenames |
|---|---|---|
| `ModelRegistry` (chat) | `^[A-Za-z0-9_.-]+\.litertlm$` | `gemma-4-E2B-it.litertlm` |
| `EmbeddingModelRegistry` | Pinned LiteRT-LM embedding container | `embeddinggemma-2-text-270m.litertlm` |
| `PaddleOcrModelRegistry` | exact 4-file set | `paddleocr-ppocrv5-mobile-{det,rec,cls}.tflite`, `paddleocr-ppocrv5-mobile-dict.txt` |

The sideload path is gated by `BuildConfig.DEBUG`. On release `user`
builds the registries refuse `Origin.EXTERNAL_FILES`/`Origin.SIDELOAD`
outright; there is no runtime knob to override this.

### Why externalFilesDir, not `/data/local/tmp/`

Historically this tooling pushed to `/data/local/tmp/`. On Android 12
(API 31) and later, **apps cannot list `/data/local/tmp/`** — the
directory itself is no longer readable by app UIDs even when
individual files inside are world-readable. Concretely:

```text
$ adb shell run-as com.adsamcik.mindlayer.debug \
    ls -la /data/local/tmp/
ls: /data/local/tmp/: Permission denied
```

`File("/data/local/tmp").listFiles()` then returns `null`, every
registry's `bundleFromDir` / `scanDir` short-circuits, and you get
`Discovered 0 PaddleOCR bundle(s)` with no obvious explanation.

The service's `getExternalFilesDir(null)` (returned by `Context`,
typically `/sdcard/Android/data/<pkg>/files/`) **is** readable by
the app's own UID without any permission song-and-dance, and `adb
push` to that path also works without root. That's now the default
sideload target. The `/data/local/tmp/` branch is still scanned on
debuggable builds for older Android versions, and remains the
script's loud-warned fallback when the service isn't yet installed
on the connected device.

## Sources

The script never downloads anything (offline-first invariant — `:app`
and `:sdk` carry no `INTERNET` permission, and this tooling honours
the same rule). Acquire the raw files yourself and drop them into
your cache directory.

### Gemma 4 E2B (chat)

- Filename: `gemma-4-E2B-it.litertlm`
- The [model ledger](model-artifact-provenance.json) pins the exact LiteRT
  Community `.litertlm` export. Check its SHA-256 before using it.

### EmbeddingGemma 2 Text 270M

- Download the [pinned LiteRT-LM container](https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/resolve/9be6e8b90982095dc05c2bd162e4b954ee4dbac7/embeddinggemma-2-text-270m.litertlm) as `embeddinggemma-2-text-270m.litertlm`.
- Check the SHA-256 against the [ledger](model-artifact-provenance.json).
  The container includes the tokenizer.
- For legacy engine debugging, a debuggable build can still load a separately
  sideloaded `embedding-*.tflite` and matching `.spm.model` pair.

### PaddleOCR PP-OCRv5 mobile (OCR)

- Filenames: `paddleocr-ppocrv5-mobile-det.tflite`,
  `paddleocr-ppocrv5-mobile-rec.tflite`,
  `paddleocr-ppocrv5-mobile-cls.tflite`,
  `paddleocr-ppocrv5-mobile-dict.txt`.
- Build with the in-repo workflow
  [`.github/workflows/build-paddleocr-models.yml`](../../.github/workflows/build-paddleocr-models.yml).
  It runs PaddleOCR → ONNX → three `.tflite` files plus a dictionary and publishes them
  as workflow artifacts. Download the artifact, unzip into your cache.
- All four files must coexist; the registry requires the complete set.

## Recommended cache layout

The script does **not** recurse. Drop everything flat, at the
standardized (gitignored) `.models` directory at the repo root:

```
<repo-root>\.models\        # or wherever $env:MINDLAYER_MODEL_CACHE points
  gemma-4-E2B-it.litertlm
  embeddinggemma-2-text-270m.litertlm
  paddleocr-ppocrv5-mobile-det.tflite
  paddleocr-ppocrv5-mobile-rec.tflite
  paddleocr-ppocrv5-mobile-cls.tflite
  paddleocr-ppocrv5-mobile-dict.txt
```

`.models/` is gitignored — never commit these files. If you already
have a cache at a different path, either move it to `.models` or keep
using `$env:MINDLAYER_MODEL_CACHE`/`MINDLAYER_MODEL_CACHE`, which
always overrides the `.models` default.

## Usage

### Windows PowerShell

```powershell
# Push everything (uses <repo-root>\.models if $env:MINDLAYER_MODEL_CACHE unset).
.\tools\dev-models\push-models.ps1 -All

# Explicit cache path override.
.\tools\dev-models\push-models.ps1 -All -Cache D:\mindlayer-models

# Just the chat model.
.\tools\dev-models\push-models.ps1 -Gemma

# Two models, specific device, dry run first.
.\tools\dev-models\push-models.ps1 -Gemma -Embeddings `
    -Device emulator-5554 -DryRun

# Force the legacy /data/local/tmp/ target (API <= 30 devices,
# or for testing the fallback branch).
.\tools\dev-models\push-models.ps1 -Paddleocr -PreferLegacyTmp
```

### macOS / Linux

```bash
# Push everything (uses <repo-root>/.models if MINDLAYER_MODEL_CACHE unset).
./tools/dev-models/push-models.sh --all

# Explicit cache path override.
export MINDLAYER_MODEL_CACHE=/data/mindlayer-models
./tools/dev-models/push-models.sh --all

./tools/dev-models/push-models.sh --gemma --embeddings --dry-run
./tools/dev-models/push-models.sh --paddleocr --device emulator-5554
./tools/dev-models/push-models.sh --paddleocr --prefer-legacy-tmp
```

### Flag reference

| PowerShell | bash | Effect |
|---|---|---|
| `-Gemma` | `--gemma` | push chat model |
| `-Embeddings` | `--embeddings` | push the EmbeddingGemma 2 container |
| `-Paddleocr` | `--paddleocr` | push the 4 OCR files |
| `-All` | `--all` | all three groups |
| `-Cache <path>` | `--cache <path>` | override `$MINDLAYER_MODEL_CACHE` / the `.models` default |
| `-Device <serial>` | `--device <serial>` | pick a target when multiple devices attach |
| `-DryRun` | `--dry-run` | print actions without pushing |
| `-PreferLegacyTmp` | `--prefer-legacy-tmp` | force legacy `/data/local/tmp/` target |

### How the push target is resolved

1. **`-PreferLegacyTmp` / `--prefer-legacy-tmp`** → `/data/local/tmp/`,
   no device query.
2. **`-DryRun` / `--dry-run`** without `-PreferLegacyTmp` → assumes the
   debug service variant is installed (most common dev case) and prints
   `/sdcard/Android/data/com.adsamcik.mindlayer.debug/files/…`.
3. **Real run**: `adb shell pm list packages` is queried for the debug
   variant first, then the release variant. First match wins; the push
   target is `/sdcard/Android/data/<pkg>/files/` and the script `mkdir
   -p`s it before pushing in case the app hasn't run yet.
4. **Neither variant installed**: loud warning, fall back to
   `/data/local/tmp/`. This branch is effectively dead on API 31+ but
   preserves the legacy UX for users who push before install on older
   devices.

### Sample dry-run output

```text
Mindlayer dev model sideload
  repo:   G:\Github\Mindlayer
  cache:  G:\Github\Mindlayer\.models
  device: (auto)
  dryRun: True
  (skipping adb/device checks in dry-run mode)
  remote: /sdcard/Android/data/com.adsamcik.mindlayer.debug/files  (service pkg: com.adsamcik.mindlayer.debug)

=== Gemma chat ===
- gemma-4-E2B-it.litertlm
  sha: manifest SHA not populated (dev placeholder), skipping verification.
  [dry-run] adb push G:\Github\Mindlayer\.models\gemma-4-E2B-it.litertlm /sdcard/Android/data/com.adsamcik.mindlayer.debug/files/gemma-4-E2B-it.litertlm
  [dry-run] adb shell ls -l /sdcard/Android/data/com.adsamcik.mindlayer.debug/files/gemma-4-E2B-it.litertlm

Done. All requested files processed cleanly (dry-run).
```

## SHA verification policy

Each module's `*_integrity.json` manifest carries pinned SHA-256
hashes:

| Module | Manifest |
|---|---|
| `gemma_model` | [`gemma_model/src/main/assets/model_integrity.json`](../../gemma_model/src/main/assets/model_integrity.json) |
| `gemma_embed_model` | [`gemma_embed_model/src/main/assets/embedding_model_integrity.json`](../../gemma_embed_model/src/main/assets/embedding_model_integrity.json) |
| `paddleocr_model` | [`paddleocr_model/src/main/assets/paddleocr_model_integrity.json`](../../paddleocr_model/src/main/assets/paddleocr_model_integrity.json) |

The script reads them and applies an advisory check:

- **Manifest SHA == `0000…0000`** (the dev placeholder you'll see
  on `main`): print
  `manifest SHA not populated (dev placeholder), skipping verification`
  and proceed.
- **Manifest SHA != zero, matches local**: print `sha: OK` and proceed.
- **Manifest SHA != zero, mismatches local**: refuse to push that
  file and add a failure to the summary. Either you have a stale
  cache or the manifest was bumped — re-fetch or rebuild.

Release builds populate the real SHAs via `-Pmodel*Sha256` Gradle
properties; that's where the strict check happens for shipping
binaries. The sideload script's check is a courtesy, not a security
boundary.

## What the script does **not** do

- **No downloads.** It never reaches the network. Mindlayer's
  privacy invariants forbid `INTERNET` in `:app`/`:sdk` and this
  tooling follows the same spirit.
- **No telemetry / third-party services.** Pure local-file + `adb`.
- **No release-artifact tampering.** It writes only to the service's
  externalFilesDir (or to `/data/local/tmp/` in the legacy fallback),
  never to APK contents, asset packs, or any signed artifact.
- **No production-gate bypass.** Release builds (`user` build type)
  refuse sideload via `BuildConfig.DEBUG`. You cannot use this on a
  shipping build, by design.

## Security note

`/sdcard/Android/data/<pkg>/files/` (the service's `externalFilesDir`)
is OS-managed app-private storage on modern Android — other apps
cannot read it without `MANAGE_EXTERNAL_STORAGE`, and the system
deletes it on uninstall. From the registry's point of view this is
the same trust tier (`Origin.EXTERNAL_FILES`) it has always treated
as a developer sideload location; there is **no security delta**
compared with the legacy `/data/local/tmp/` path.

The actual production gate is `BuildConfig.DEBUG`. On a non-debuggable
`user` build, even if you push files into the service's externalFilesDir
(or `/data/local/tmp/`), the runtime registries will not load them —
the developer-tier `Origin` branches are compiled-out at the
predicate level. The script enforces the same constraint client-side:
it refuses to push unless the target device reports `ro.debuggable=1`
or `ro.build.type` ∈ {`userdebug`, `eng`} **or** the debug service
variant (`com.adsamcik.mindlayer.debug`) is already installed — either
condition is sufficient, since the debug package's own
`BuildConfig.DEBUG=true` is what the runtime actually checks.

If you need to test integrity-gated behaviour, build the AI Asset
Pack flavour normally; sideload is for code-iteration ergonomics,
not for security testing.

## Running instrumented tests without wiping models

`./gradlew :app:connectedDebugAndroidTest` (and Android Studio's "Run"
gutter) drive AGP's install → test → **uninstall** cycle. That final
uninstall deletes the service app's `externalFilesDir`, taking the
~3 GB of pushed models with it — so the next inference fails with
`MLERR:1003:Model file missing` until you re-push. **CI is the only
safe place for `connectedAndroidTest`** because CI AVDs are throw-away.

To run the instrumented (`androidTest`) suite on a model-loaded dev
device, use the model-preserving runner instead. It builds the
code-only app APK + the test APK, `adb install -r`s both (which
preserves `externalFilesDir`), and `am instrument`s the test package
directly — it **never** calls `adb uninstall` / `pm clear`:

```powershell
# Windows PowerShell — one fast, model-independent class (proves the loop is safe)
.\scripts\dev-instrument.ps1 -Class com.adsamcik.mindlayer.service.security.DbKeyProviderTest

# Whole app suite against a specific emulator
.\scripts\dev-instrument.ps1 -Device emulator-5554

# SDK instrumented tests (self-instrumenting — model-safe regardless)
.\scripts\dev-instrument.ps1 -Module sdk
```

```bash
# macOS / Linux
./scripts/dev-instrument.sh --class com.adsamcik.mindlayer.service.security.DbKeyProviderTest
./scripts/dev-instrument.sh --device emulator-5554
./scripts/dev-instrument.sh --module sdk
```

Model-dependent tests (`assumeTrue`-guarded) run for real when the
models are present and skip cleanly when they are not. Use
`-DryRun` / `--dry-run` to print the exact `adb` commands first.

## Related

- AI Pack bundling toggles (sibling PR): selective
  `-Pmindlayer.bundleGemma=false` / `bundleEmbeddings` /
  `bundlePaddleocr` flags on `app/build.gradle.kts`. Combine those
  with this script for the full "small APK + fast model push" loop.
- Engine code: `app/src/main/kotlin/com/adsamcik/mindlayer/service/engine/`.
- Privacy invariants:
  [`.github/instructions/privacy-offline.instructions.md`](../../.github/instructions/privacy-offline.instructions.md).

# Releasing Mindlayer to Google Play

This document is the end-to-end flow for cutting a release build, signing it
locally, and uploading it to the Play Console. The production AAB contains
multi-gigabyte on-demand asset packs and exceeds GitHub's 2 GiB release-asset
limit, so hosted CI does not build or publish the Play bundle.

Open the Mindlayer project in Android Studio with JDK 21 as the Gradle JDK
and Android SDK Platform 37.1 installed.
Use the [signed bundle wizard](#14-build-through-android-studio) to select your
upload key, or set up **Mindlayer - Build signed Play bundle** for repeat builds.
Both flows need the [local model cache](#23-build-the-release-aab).

---

## 1. One-time setup

### 1.1 Select your upload key

For an existing Play listing, use the upload key registered in **Play Console >
App integrity > App signing**. For a first release without an upload key, create
one and store the keystore and its credentials securely outside the checkout.

Android Studio can create the keystore during **Build > Generate Signed App
Bundle or APK** by selecting **Create new**. The equivalent command-line setup
is:

```powershell
# Windows / PowerShell — run from the repo root.
keytool -genkey -v `
    -keystore ..\mindlayer-release.jks `
    -alias mindlayer `
    -keyalg RSA `
    -keysize 4096 `
    -validity 36500
```

```bash
# macOS / Linux
keytool -genkey -v \
    -keystore ../mindlayer-release.jks \
    -alias mindlayer \
    -keyalg RSA -keysize 4096 -validity 36500
```

Placing the `.jks` **outside the repo** avoids ever accidentally committing
it. A `.gitignore` rule still catches `*.jks` / `*.keystore` inside the repo
as belt-and-braces.

### 1.2 Configure direct Gradle signing (optional)

Skip this section when using Android Studio's **Generate Signed App Bundle or
APK** wizard; the IDE securely injects the selected credentials for that build.

To run `:app:bundleRelease` directly from a terminal or the Gradle tool window,
copy the template and fill in the real values:

```powershell
Copy-Item keystore.properties.example keystore.properties
# Edit keystore.properties and set storeFile / passwords / alias.
```

`keystore.properties` is `.gitignore`d. The format:

```properties
storeFile=../mindlayer-release.jks
storePassword=<store-password>
keyAlias=mindlayer
keyPassword=<key-password>
```

`storeFile` is resolved relative to the **repo root**.

### 1.3 Verify direct Gradle signing

```powershell
./gradlew.bat :app:signingReport
```

Under `Variant: release`, confirm the SHA-1/SHA-256 fingerprints match the
key you configured. If no release signing configuration or fingerprints appear,
`keystore.properties` is missing or its `storeFile` path does not resolve.

### 1.4 Build through Android Studio

1. Select **Build > Generate Signed App Bundle or APK**.
2. Choose **Android App Bundle**, select the `app` module, and continue.
3. Select your Play upload keystore and alias, and enter the passwords.
4. Choose the `release` build variant and finish.

No `keystore.properties` file is required for this path. The release signing
guard recognizes Android Studio's injected credentials while still rejecting
unsigned Play-bound builds. Android Studio writes the AAB to the destination
selected in the wizard.

For repeat builds, configure the local `keystore.properties` in section 1.2,
sync Gradle, and select **Mindlayer - Build signed Play bundle** in the run
configuration dropdown. Click **Run**. This configuration enables all four
on-demand packs, requires signing, and recomputes model hashes for each build.
The result is `app/build/outputs/bundle/release/app-release.aab`. Run the
[bundle checks](#25-verify-the-bundle-before-uploading) on that file.

---

## 2. Cutting a release

### 2.1 Set the release version

Edit `publishVersion` in the root `build.gradle.kts`:

```kotlin
val publishVersion = findProperty("publishVersion")?.toString() ?: "1.0.0"
```

The app's `versionName` and monotonic `versionCode` derive from this value.
Update `CHANGELOG.md` with the matching release version.

Commit both changes with a message like:

```
chore(release): prepare 1.0.0
```

### 2.2 Publish SDK artifacts

Run the release checks from the exact main-based source that will be tagged:

```powershell
python scripts/ci/release-metadata.py --version 1.0.0
./gradlew.bat assembleDebug testDebugUnitTest :app:testReleaseUnitTest lintDebug
```

Use the intended release version in the metadata command. Preserve unfinished
local work outside the release commit. After the release changes are integrated
into `main` and main has been pushed, create and push its matching `v<semver>` tag:

```powershell
git tag v1.0.0
git push origin v1.0.0
```

The tag workflow requires that the tagged commit is in remote main's history,
and that its committed default version and dated changelog match the tag. It
runs debug and release unit tests plus lint before publishing. The GitHub
Release uses the matching changelog entry. Branch-only package publication is
not supported.

The workflow publishes the Maven artifacts to GitHub Packages:

- `com.adsamcik.mindlayer:shared`
- `com.adsamcik.mindlayer:sdk`
- `com.adsamcik.mindlayer:sdk-camerax`
- `com.adsamcik.mindlayer:sdk-camera-launcher`

All use the tag's version and must be consumed at the same version. See
[`SDK_INTEGRATION.md`](../sdk/SDK_INTEGRATION.md) for client setup.

### 2.3 Build the release AAB

Use either [Android Studio flow](#14-build-through-android-studio), or run
Gradle with the `keystore.properties` setup from section 1.2. Models for a local
release live in the gitignored `<repo-root>\.models` directory by default. Set
`MINDLAYER_MODEL_CACHE` or `-Pmindlayer.modelCache=<dir>` to use another flat
cache. The build hashes the selected files, stages the on-demand asset packs,
and splits Gemma into two fragments of at most 1,350,000,000 bytes for the app
to reconstruct after download.

```powershell
./gradlew.bat :app:validateReleaseSigning :app:bundleRelease --no-configuration-cache `
    '-Pmindlayer.allowUnsignedRelease=false' `
    '-Pmindlayer.bundleGemma=true' `
    '-Pmindlayer.bundleEmbeddings=true' `
    '-Pmindlayer.bundlePaddleocr=true'
```

The cache must contain these six files (the orientation classifier is the
only one the OCR engine can run without, but the release guard still expects
it):

```
gemma-4-E2B-it.litertlm
embeddinggemma-2-text-270m.litertlm
paddleocr-ppocrv5-mobile-det.tflite
paddleocr-ppocrv5-mobile-rec.tflite
paddleocr-ppocrv5-mobile-cls.tflite
paddleocr-ppocrv5-mobile-dict.txt
```

Output:

```
app/build/outputs/bundle/release/app-release.aab
```

This is the file you upload to Play. It is:

* **Signed** with the key selected in Android Studio, `keystore.properties`, or
  CI credentials. Direct `bundleRelease` fails when signing credentials are
  absent. For local packaging diagnostics only, the explicit
  `-Pmindlayer.allowUnsignedRelease=true` override permits an unsigned bundle;
  never upload that output to Play.
* **Minified and shrunk** via R8 using `app/proguard-rules.pro`.
* **Packaged with standard on-demand PAD packs** declared in `app/build.gradle.kts`:
  `:gemma_model`, `:gemma_model_part_2`, `:gemma_embed_model`, and
  `:paddleocr_model`. Validate delivery through an internal Play track or
  bundletool local testing; the dashboard preflights ~6 GB free space before
  the Gemma request.

> ⚠️ The Gemma `.litertlm`, PaddleOCR `.tflite`/dictionary files, and
> EmbeddingGemma artifacts are **not** checked into git. A release build fails
> fast with a clear message if neither `<repo-root>\.models` nor
> `MINDLAYER_MODEL_CACHE`/`-Pmindlayer.modelCache` supplies a required file.
> Debug builds keep advisory model-hash behavior and the sideload path for local
> development.
>
> The build compares EmbeddingGemma 2 with the fixed publisher digest in
> `embedding_model_integrity.json`. To change that artifact, update the
> provenance ledger and qualify the new container before updating the pin.

#### Pre-release model artefact storage and SHA variables

Model binaries are stored outside git because they are large release artefacts,
not source files. Before a **local** release build, retrieve the vetted artefacts
from the project's private model artefact store and drop them flat into
`<repo-root>\.models` by default, or the directory selected through
`MINDLAYER_MODEL_CACHE` / `-Pmindlayer.modelCache`. The build hashes those
files and verifies EmbeddingGemma 2 against its checked-in source pin.

For PaddleOCR refreshes, the manual `build-paddleocr-models.yml` workflow emits
an `expected_shas.txt` artifact whose values should match the hashes derived by
the release build. SHA override properties remain available for controlled
local reproduction for Gemma 4 and PaddleOCR.


### 2.4 (Optional) Build a signed universal APK for side-loading

Play Store only accepts AAB, but you may want an APK for direct install:

```powershell
./gradlew.bat :app:assembleRelease --no-configuration-cache
```

Output:

```
app/build/outputs/apk/release/app-release.apk
```

For a signed APK, use **Build > Generate Signed App Bundle or APK** and select
**APK**, or configure `keystore.properties` before running the command above.
The unsigned override is for local diagnostics only and must not be distributed.

### 2.5 Verify the bundle before uploading

Set `$bundletool` to the path to the downloaded
[bundletool JAR](https://developer.android.com/tools/bundletool).

```powershell
$bundle = 'app\build\outputs\bundle\release\app-release.aab'
$bundletool = 'C:\path\to\bundletool-all.jar'
jarsigner -verify $bundle
keytool -printcert -jarfile $bundle
java -jar $bundletool validate "--bundle=$bundle"
java -jar $bundletool dump manifest "--bundle=$bundle" --module=base
jar tf $bundle | Select-String '^base/assets/model-licenses/'
Get-FileHash -Algorithm SHA256 $bundle
```

For a wizard build, set `$bundle` to the file in the destination you selected.
Confirm `jarsigner` reports `jar verified` and compare the certificate SHA-256
to the **upload key certificate** in Play Console. The base manifest should
identify `com.adsamcik.mindlayer` and the intended version. For
`1.0.0-alpha.11`, the expected `versionCode` is `10000011`. Gradle checks the
four stable asset-pack names, the exact embedding pack contents, and the
Apache license and model notice in the base module.
Keep the AAB hash with the validation results. See
[Android app signing](https://developer.android.com/studio/publish/app-signing).

Run the model provenance gate on the exact signed bundle after building and
before distributing it. It checks the generated model manifests against the
provenance ledger, hashes all seven packaged model files and compares both
packaged license files with the repository.

```powershell
.\scripts\validate-model-provenance.ps1 -RequireComplete -BundlePath $bundle
```

The [model provenance evidence](../models/PLAY_MODEL_PROVENANCE.md) records the
verified identities and licenses. The gate accepts unchanged publisher binaries
with matching immutable publisher receipts, including their SHA-256, byte size
and license. Unknown upstream export details remain recorded. Mindlayer's own
conversions and delivery transformations require complete conversion records.
Pass the gate before distributing the model-bearing AAB via any Play track.
Bundle signing, packaged-byte verification and Play-installed testing are
separate release checks.

---

## 3. Uploading to the Play Console

1. After bundle and model verification, upload the AAB to Mindlayer's
   **Internal testing** track and use the matching `CHANGELOG.md` entry.
   Add invited Play accounts, share the opt-in link, and identify a feedback
   contact in the invitation. The current model notices and Apache 2.0 text
   are included in the bundle. [Play internal testing](https://support.google.com/googleplay/android-developer/answer/9845334)
2. On an eligible Android device with at least 8,000,000,000 bytes of
   kernel-reported RAM, install Mindlayer from Play and download the on-demand
   packs from its Models screen. Verify interrupted download recovery and
   verified model reuse on upgrade. Record the service version and Play app
   signing certificate with the run.
   Verify that an upgrade from a previous embedding-model install uses
   EmbeddingGemma 2 and reports `embeddinggemma-2-text-270m` to clients.
3. Use the production Starlit Coffee 1.7.0 build with the Play-installed
   Mindlayer. Approve access in the consent flow, scan a coffee label through
   editable review, then revoke access and confirm bundled OCR and manual
   entry are still available.
4. Review Data safety and the special-use foreground service declaration
   against the packaged app and its actual data flows. Promote the tested
   bundle to production once the Play release requirements are satisfied.

---

## 4. Ongoing signing hygiene

* **Never** commit `keystore.properties` or the `.jks` file. Both are
  `.gitignore`d, but double-check before every `git push`.
* If you enable Play App Signing ("upload key" model), the `.jks` above
  becomes your **upload key**. Play holds the real signing key. Losing the
  upload key is recoverable via Play's upload-key reset; losing the
  pre-app-signing legacy release key is **not** recoverable.
* Keep at least two offline backups of the keystore file. Store the
  passwords separately from the `.jks`.
* Rotate passwords (not the key itself) if you suspect compromise.

---

## 5. CI vs. local builds

| Task                            | CI                           | Local                                    |
|---------------------------------|------------------------------|------------------------------------------|
| `:app:assembleDebug`            | ✅ every push                 | ✅                                        |
| `:app:testDebugUnitTest`        | ✅ every push                 | ✅                                        |
| `:app:connectedDebugAndroidTest`| ✅ every push (API 33 AVD)    | ✅ with connected device                  |
| `lintDebug`                     | ✅ every push                 | ✅                                        |
| `:app:bundleRelease` (unsigned) | ❌ not built in hosted CI | ✅ for local packaging diagnostics only; never upload to Play |
| `:app:bundleRelease` (signed)   | ❌ model payload and upload key are intentionally local/private | ✅ through Android Studio's signing wizard or `keystore.properties` |
| **`v*` tag → attached AAB on GitHub Release** | ❌ the PAD bundle exceeds GitHub's 2 GiB release-asset limit | Upload the signed AAB directly to Play Console |
| **`v*` tag → attached debug APK on GitHub Release** | ✅ on every release tag — `publish.yml`'s `release-apk` job builds a code-only **debug** APK (AI packs excluded via `-Pmindlayer.bundle*=false`) and attaches `mindlayer-service-debug-<tag>.apk` (~78 MB) to the Release. Debug-signed by the in-repo keystore; needs no model artefacts or signing secrets. Testers sideload it and push models with `tools/dev-models/push-models.*`. A *release* code-only APK is deliberately **not** built: its integrity manifests ship inside the excluded AI-pack modules, so a non-debuggable build rejects sideloaded models. A full APK with models (~2.5 GB) exceeds GitHub's 2 GiB asset cap. | — |

Hosted CI validates code, tests, and lint without access to the private model
payload or upload key. The release owner builds the signed AAB locally from the
vetted model cache, validates it with bundletool, and uploads it directly to
Play Console. GitHub Releases continue to publish the SDK pointer and code-only
debug APK, but never an unsigned or oversized production AAB.

### 5.1 Dependency-integrity policy (F-067)

Mindlayer relies on **Maven Central's repository signing** (TUF-style) plus
`https`-only resolvers (`google()`, `mavenCentral()` via the locked
`dependencyResolutionManagement` block in `settings.gradle.kts`) for binary
integrity, **not** on a local `gradle/verification-metadata.xml`.

Why: the Android Gradle Plugin's auto-resolved `aapt2` distribution is
platform-specific (one artifact per `windows`/`linux`/`darwin`), and a
locally-generated `verification-metadata.xml` only captures the developer's
own platform. Either every contributor regenerates the file on every
gradle-version bump, or CI fails for half the team. The maintenance burden
turned out to materially exceed the marginal security benefit for a
pinned-dep, signature-verified Maven setup; this is the same trade-off the
Phase 2 rubber-duck review documented when first considering F-067.

If your threat model requires local hash verification, run:

```bash
./gradlew --write-verification-metadata sha256 help
```

and add a per-platform component for `com.android.tools.build:aapt2`
(plus any platform-conditional native artifacts). This is opt-in
per-fork; we accept the friction so the default contributor path stays
unblocked.

---

## 6. Troubleshooting

* **Upload key mismatch** means the AAB's signer differs from the upload key
  registered in Play Console. Check the key selected in the wizard or the
  `storeFile` and `keyAlias` in `keystore.properties`.
* **Version code already used** means the next upload needs a higher code.
  Update `publishVersion` and `CHANGELOG.md` as described in section 2.1.
* **R8 strips something legitimate and the app crashes at runtime** — add
  a narrow `-keep` rule to `app/proguard-rules.pro` (for app-owned code)
  or `sdk/consumer-rules.pro` / `shared/consumer-rules.pro` (for types
  downstream apps rely on). Never disable R8 globally as a workaround.
* **Lint fails on release with `MissingTranslation`** — if you add a new
  user-facing string without translations, add `translatable="false"` on
  the `<string>` element *or* provide translations. `MissingTranslation`
  is a fatal release-check (see `lint { fatal += … }` in
  `app/build.gradle.kts`).

---

## 7. Hardware-touching PR checklist

Emulator CI catches API-level regressions but cannot exercise the NPU/GPU
backends, real thermal throttling, true low-RAM device tiers, or the
foreground-service lifecycle that Android imposes on physical hardware. PRs
that touch any of the surfaces below **must** be verified on at least one
real device by the author before merge. The **npu-soc-list-expansion
(F-080)** work explicitly depends on this checklist as its real-device
validation gate.

### Trigger paths

A PR is "hardware-touching" if it modifies any of:

* `app/src/main/kotlin/com/adsamcik/mindlayer/service/engine/**` — engine,
  thermal, memory, NPU SoC list, session/inference orchestration
* `app/src/main/kotlin/com/adsamcik/mindlayer/service/MindlayerMlService.kt`
  — foreground-service lifecycle (`startForeground` / `stopForeground`,
  `specialUse` promotion/demotion, binder-death linkage)
* `app/src/main/AndroidManifest.xml` — `foregroundServiceType`,
  service `<intent-filter>`, signature-level permissions, process name
* `gemma_model/**` — the Play AI Pack module that delivers the
  `.litertlm` weights

### Verification steps

Copy this block into the PR description and tick every box that applies.

```markdown
- [ ] Built and installed on at least one real device per ABI we ship
      (`arm64-v8a` mandatory; `armeabi-v7a` only if the F-079
      `litertlm-aar-abi-inspection` allow-list confirms the AAR exposes it).
- [ ] Tested device-tier extremes: at least one **≤ 6 GB** device and one
      **≥ 12 GB** device, so `MemoryBudget` tier selection is exercised at
      both ends.
- [ ] Captured `adb logcat -s "Mindlayer.*:D"` for a 3-message inference
      run and attached the trimmed log to the PR description (no prompt or
      output text — log metadata only, per the no-PII invariant).
- [ ] Confirmed the **dashboard** renders the correct thermal band and
      memory tier *during* inference (not just at idle).
- [ ] **EngineManager change?** Exercised every backend (NPU / GPU / CPU)
      that the test devices support, OR documented in the PR why a backend
      could not be exercised on the available hardware.
- [ ] **FGS lifecycle change?** Backgrounded the app mid-inference (Home
      key, then a 30 s wait) and confirmed the token stream still
      completes without `ForegroundServiceDidNotStartInTimeException` or
      premature termination.
- [ ] **NPU SoC list change?** (any edit to `QUALCOMM_NPU_SOCS`,
      `MEDIATEK_NPU_SOCS`, `GOOGLE_TENSOR_NPU_SOCS`, or
      `SAMSUNG_NPU_SOCS`): tested on a **Pixel 6 or newer** *and* a
      **recent Samsung flagship** (Galaxy S22 or newer), since the
      Tensor and Snapdragon NPU paths diverge.
```

### What this list deliberately leaves out

* API-level matrix coverage (26 / 33 / 34) — handled by emulator CI.
* Unit-test regressions — handled by `:app:testDebugUnitTest` and
  `:sdk:testDebugUnitTest` on every push.
* Static lint and AIDL drift — handled by `lintDebug` and the AIDL
  byte-identity check.

Once F-078 (extended emulator matrix) and F-079
(litertlm-aar-abi-inspection) land, items in the checklist that those
gates fully cover should be removed. The list above is the **upper bound**
— too long means people skip it.

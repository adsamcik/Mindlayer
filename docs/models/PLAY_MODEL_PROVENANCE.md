# Mindlayer models for Play internal testing

The [ledger](model-artifact-provenance.json) records the exact models for
Mindlayer `1.0.0-alpha.11` with LiteRT-LM `0.20.1` and LiteRT `2.4.1`.
The earlier test-signed bundle at `7428aae` used LiteRT-LM `0.17.1`,
LiteRT `2.2.0` and EmbeddingGemma 300M. Its packaging and OCR checks describe
that earlier build.

## Gemma 4 E2B

The [LiteRT Community upload](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/6e5c4f1e395deb959c494953478fa5cec4b8008f/gemma-4-E2B-it.litertlm)
matches the full 2,588,147,712-byte local file by SHA-256. Concatenating the
two staged fragments reproduced the publisher's SHA-256. The split in
[`provisionGemmaFragments`](../../build.gradle.kts) changes delivery only.

The [LiteRT-LM header schema](https://github.com/google-ai-edge/LiteRT-LM/blob/main/schema/core/litertlm_header_schema.fbs)
identifies the SentencePiece section at offset 32,768 and `LlmMetadataProto`
at 16,384. The 11,995-byte `jinja_prompt_template` field hashes to the same
value as the [template from that upload](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/blob/6e5c4f1e395deb959c494953478fa5cec4b8008f/chat_template.jinja).
The tokenizer and decoder signature evidence came from the local binary.
The cache tensor's length of 32,003 is an exported tensor dimension. Runtime
context limits and on-device behavior still need their own evidence.

The container header records author `The ODML Authors`, UUID
`2fa073f5-2d5e-44ff-8bb9-64d926dc40e2` and creation time
`2026-04-28T22:06:55.560103+00:00`. The LiteRT-LM builder uses these fields
for container metadata. [Header schema](https://github.com/google-ai-edge/LiteRT-LM/blob/main/schema/core/litertlm_header_schema.fbs) · [Builder source](https://github.com/google-ai-edge/LiteRT-LM/blob/main/python/litert_lm_builder/litertlm_builder.py)

All ten TensorFlow Lite sections embed TensorFlow `2.22.0`, converter API
version `2` and source format `TF_SAVED_MODEL`. Nine sections record
`QUANTIZATION_AWARE_TRAINING`, and the audio adapter records no optimization
modes. The publisher describes the mobile build as mixed 2-, 4- and 8-bit.
[Conversion metadata schema](https://github.com/tensorflow/tensorflow/blob/master/tensorflow/compiler/mlir/lite/schema/conversion_metadata.fbs) · [LiteRT model card](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm)

A LiteRT Torch contributor identifies variants of Google's Gemma 4 E2B
mobile QAT checkpoint as inputs to the prebuilt LiteRT-LM family, using
quantized Safetensors conversion. This identifies the checkpoint family.
The exact input revision and historical invocation for Mindlayer's artifact
remain open. The public multimodal export command documented in November
2026 postdates this container's April 2026 creation.
[Contributor's checkpoint clarification](https://github.com/google-ai-edge/litert-torch/issues/998#issuecomment-4704841731) · [Public multimodal export](https://github.com/google-ai-edge/litert-torch/issues/1039#issuecomment-6821491874)

## EmbeddingGemma 2 Text 270M

The downloaded 164,626,432-byte CPU/GPU container matches the publisher's
SHA-256. It includes a SentencePiece BPE tokenizer and two TFLite models.
Both record TensorFlow `2.22.0`, API version `2`, `TF_SAVED_MODEL` and
`QUANTIZATION_AWARE_TRAINING`. The two model sections have separate external
weight sections inside the same container. The publisher specifies int4
per-channel weights for the transformer and embedder.
[Pinned publisher artifact](https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/blob/9be6e8b90982095dc05c2bd162e4b954ee4dbac7/embeddinggemma-2-text-270m.litertlm) · [Model card](https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/blob/9be6e8b90982095dc05c2bd162e4b954ee4dbac7/README.md)

Hugging Face records the container upload at
`8c9f652b5233a80313d5c848f3656e492cf0397f`. The pinned revision also
includes later documentation, and its model file has the same verified
SHA-256. Google's technical report describes the per-channel int4 backbone
and quantization-aware training after checkpoint merging, initialized and
distilled from a frozen floating-point checkpoint. The report establishes
the training method for the model family. The individual checkpoint digest
and the LiteRT export invocation remain open.
[Model upload](https://huggingface.co/litert-community/embeddinggemma-2-text-270m-litert-lm/commit/8c9f652b5233a80313d5c848f3656e492cf0397f) · [Technical report](https://arxiv.org/html/2610.37364v1)

Mindlayer uses the native LiteRT-LM Kotlin embedding engine with a 2,048-token
limit and an embedded BPE tokenizer. It returns 768, 512, 256 or 128 dimensions
under model ID `embeddinggemma-2-text-270m`. Rebuild stored vector indexes
before comparing new embeddings. The Kotlin API supplies vectors without
token counts, so the existing result field uses zero for unavailable.
[LiteRT-LM embedding API](https://developers.google.com/edge/litert-lm/embedding_models#kotlin)

Two Binder tests passed on the existing Android 37.2 x86_64 emulator
with 16 KB pages and 10,424,348,672 bytes of kernel-reported RAM.
CPU inference returned a normalized 768-dimensional vector, and two
different texts produced distinct 128-dimensional vectors. Both tests used
the pinned downloaded container. The LiteRT-LM JNI library links against
`libLiteRt.so`. Its published POM declares LiteRT 2.4.1. The 2.4.2 trial
crashed during engine initialization. [LiteRT-LM 0.20.1 Maven POM](https://dl.google.com/dl/android/maven2/com/google/ai/edge/litertlm/litertlm-android/0.20.1/litertlm-android-0.20.1.pom)

## Publisher artifact identity and export evidence

The two pinned Hugging Face revisions report file sizes and SHA-256 values
that match the local cache, and both publisher cards declare Apache 2.0.
The ledger records the immutable source revision and verifies each publisher
receipt against its pinned file hash, byte size and Apache 2.0 license.
Mindlayer accepts these unchanged official binaries for distribution.
Google's export guide covers newly produced artifacts.
[Gemma 4 file receipt](https://huggingface.co/api/models/litert-community/gemma-4-E2B-it-litert-lm/revision/6e5c4f1e395deb959c494953478fa5cec4b8008f?blobs=true) · [EmbeddingGemma 2 file receipt](https://huggingface.co/api/models/litert-community/embeddinggemma-2-text-270m-litert-lm/revision/9be6e8b90982095dc05c2bd162e4b954ee4dbac7?blobs=true) · [Gemma 4 export guide](https://gemma.ai/deployment/litert/)

- **Gemma 4 E2B** `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`
  with container UUID `2fa073f5-2d5e-44ff-8bb9-64d926dc40e2`.
- **EmbeddingGemma 2 Text 270M** `2d079ee2f6f066b1f368e8d7c819f55214eaef1d0513b312321901f30ab286fb`
  with container UUID `a9b53e53-46c2-4bf3-a5b1-aa5043bdc029`.

For each file, the exact upstream checkpoint revision and digest, exporter,
quantizer and packaging tool revisions, original commands and configuration,
and any separate calibration inputs remain unverified. The quantization-aware
training flag establishes the declared conversion mode. These unknown publisher
details are recorded without claiming that the upstream export is reproducible.
Mindlayer's own transformations retain their complete conversion records.

## PaddleOCR

The surviving `.models/expected_shas.txt` lists all four current output
hashes. The [July 13 conversion run](https://github.com/adsamcik/Mindlayer/actions/runs/29280156618)
matches that cache's date and points to this [workflow revision](https://github.com/adsamcik/Mindlayer/blob/85f02760fd5a8a557e8200f2a4bb09e2f47c1a25/.github/workflows/build-paddleocr-models.yml).
GitHub still records the successful job. Its artifact is unavailable and its
log endpoint returns HTTP 410, so the exact dispatch inputs and historical
PaddleX archive hashes remain unverified. The local Docker conversion reproduces
the orientation hash. Its detection and recognition hashes differ.

On 14 December 2026 the three current PaddleX archives matched the graphs,
weights, and configuration files in the immutable PaddlePaddle model revisions
recorded in the ledger. These are prospective conversion inputs. The archived
July job would need its own input records to establish the same match.

The historical workflow defines Paddle2ONNX opset 17, fixed input shapes,
ONNX simplification, `onnx2tf -tb tf_converter -ofgd -cgdc -ois … -osd`, then
the GPU operator fixup. Its output is float32 and the recipe uses no calibration.
The cached TFLite models declare float32 inputs at `[1, 640, 640, 3]`,
`[1, 48, 320, 3]` and `[1, 80, 160, 3]` for detection, recognition and
text-line orientation, respectively. The recognition output has 18,385 classes.

The [PaddleOCR v3.5.0 dictionary](https://github.com/PaddlePaddle/PaddleOCR/blob/33cbdd9deb2e00f61e7966db70669b249c005a37/ppocr/utils/dict/ppocrv5_dict.txt)
was independently reproduced. Appending a single space and LF to the
upstream LF-terminated file produced the exact 74,014-byte cache file.

## Fresh PaddleOCR conversion

The [15 December 2026 licensed run](https://github.com/adsamcik/Mindlayer/actions/runs/49600936665)
completed from workflow commit `05b6489de58b949e4a1565d303c252881da41e99`.
All four outputs reproduce the release pins byte for byte. The downloaded ZIP
matched GitHub's SHA-256. Verification matched the four inputs and six extracted
converter files to their recorded hashes, the recipe and license files to the
workflow commit, and the outputs to the recorded sizes and hashes. The installed
package lists were identical before and after conversion. The three TFLite
models declare the expected float32 I/O signatures, and the dictionary has
18,384 character entries for the 18,385-class recognition model.

The [first run](https://github.com/adsamcik/Mindlayer/actions/runs/49597994762)
on the same pinned inputs reproduced recognition, orientation, and the
dictionary. Its detector was 4,765,560 bytes with SHA-256
`cce5a314970c692d3cb2a5d5add3bab36694b1de94b15533955035ba01c30296`.
Compared with the release detector, only two float32 constant buffers differ.
The 366 changed bytes represent 363 changed values, each within two units in
the last place. Check output hashes on each run because these hosted results
show variation in the detector.

A short CPU OCR test on the existing Android 37.2 x86_64 emulator (16 KB
pages, 10,424,348,672 bytes of kernel-reported RAM) compared the pinned and
first-run detectors against the same recognition, orientation, and dictionary
files. Both returned the three reference lines from one synthetic image with
Mindlayer `1.0.0-alpha.11` and LiteRT `2.2.0`. The licensed archive matches
the tested release-side inputs for all four models. Play delivery and pairing
with Starlit Coffee 1.7.0 remain internal-track checks.

Run the manual **Build PaddleOCR PP-OCRv5 mobile .tflite models** workflow on
the GitHub ref carrying the updated recipe. The [input verifier](../../scripts/build-paddleocr-models/fetch-ci-inputs.sh)
checks the three PaddleX archives and the immutable dictionary against their
SHA-256 pins before extraction or conversion. The job uses Paddle2ONNX 2.1.0
and onnx2tf 2.4.0 with the shared dependency requirements.

Save `paddleocr-ppocrv5-mobile-<run-id>-<attempt>` in the release evidence
store before the Actions artifact expires. Keep the four outputs, the license
and modification notice, `expected_shas.txt`, and the `provenance/` folder
together. The folder records
the fetched URLs, verified digests, extracted converter input hashes, source
commit, runner, installed packages, conversion commands and output sizes.
Review the candidate hashes against the ledger. Qualify any replacement with
Mindlayer's actual OCR runtime and the Starlit Coffee 1.7.0 test before using
it in a subsequent release candidate.

## Model license materials

All three model families in the candidate use Apache 2.0. The release
includes the Apache license text and a notice that identifies each upstream
model and Mindlayer's changes. The bundle check verifies the two files in
the base module and the exact contents of the embedding asset pack.
[Packaged files](../../app/src/release/assets/model-licenses/) · [Gemma Apache license](https://gemma.ai/resources/apache-2/) · [EmbeddingGemma 2 license](https://gemma.ai/models/embeddinggemma/model-card-v2/)

Local packaging verification used a disposable key. Bundletool validated
the four asset packs and the base manifest for `com.adsamcik.mindlayer`
`1.0.0-alpha.11` (10000011). All seven packaged model payloads matched the
ledger, and the two license files matched the repository copies byte for
byte. The verified AAB was built from `7f32c955` and has SHA-256
`3f96e72b3f2ab582a44a6038fc2951075aabd2a129a5c15bc207a0461723f9f3`.
The Play upload certificate and Play-installed pairing remain open.

On 19 December 2026, the current catalog at `842d81f` with the Android
37.1 compile SDK correction built an unsigned release diagnostic AAB.
Release lint reported zero errors, all nine release-variant unit tests
passed, and bundletool validated the four asset packs and base manifest
for `1.0.0-alpha.11` (10000011). The strict provenance check verified all
seven packaged model payloads and both license files. The diagnostic AAB
SHA-256 was
`fc1d86a1ef659d4eccff64286e7fdf438fd62228e8b0003e40b45f48c4c3c998`.
Build a fresh signed AAB with the registered upload key for Play.

## Before Play distribution

- Retain the verified publisher receipts for Gemma 4 and EmbeddingGemma 2.
  For OCR, retain the verified workflow revision, dispatch inputs, source
  archive SHA-256 values, and output hashes from the reproduced conversion.
- Verify the Apache license, model notices and exact embedding pack contents
  in the upload-signed bundle. Use the normal internal-track invitation.
  [Release guide](../project/RELEASE.md#3-uploading-to-the-play-console)
- Run `scripts/validate-model-provenance.ps1 -RequireComplete -BundlePath $bundle`
  on the upload-signed AAB built with the verified cache. `releaseReady` records
  provenance readiness alone.
  Google Play's internal track distributes the bundle to testers. Use the
  [signed-bundle verification and test flow](../project/RELEASE.md#3-uploading-to-the-play-console)
  once the evidence is complete. [Play internal testing](https://support.google.com/googleplay/android-developer/answer/9845334)

# Mindlayer models for Play internal testing

This evidence is for the model cache and runtime pair in Mindlayer
`1.0.0-alpha.11` at `7428aae` (`LiteRT-LM 0.17.1`, `LiteRT 2.2.0`). The
[ledger](model-artifact-provenance.json) records the exact files and hashes.
All seven cache files and both staged Gemma fragments matched their recorded
lengths and hashes. The locally test-signed bundle also matched the eight
distributed files across its four on-demand packs.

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

The publisher describes mixed 2-, 4- and 8-bit weights for the mobile build.
The exact producer versions, export command, and calibration record for this
file are still missing. Google's export guide gives a general procedure.
[Model card](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm) · [Export guide](https://developers.google.com/edge/litert-lm/models/gemma-4)

## EmbeddingGemma

Both locally renamed files match the size and published LFS SHA-256 for the
[2,048-token mixed-precision weights](https://huggingface.co/litert-community/embeddinggemma-300m/blob/459f1d37fec9635eb1730ebdbc219bfc3226c8e7/embeddinggemma-300M_seq2048_mixed-precision.tflite)
and [SentencePiece tokenizer](https://huggingface.co/litert-community/embeddinggemma-300m/blob/459f1d37fec9635eb1730ebdbc219bfc3226c8e7/sentencepiece.model).
The model card describes int4 weights for embeddings, feedforward and
projections, and int8 attention. The exact weights exporter, commands, and
calibration record are still missing. [Model card](https://huggingface.co/litert-community/embeddinggemma-300m)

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

The release source set includes the [model license folder](../../app/src/release/assets/model-licenses/).
The Apache license text comes from the Apache Software Foundation. The
EmbeddingGemma agreement and use policy are copies of Google's published
plain-text exports. The notice identifies each upstream model and Mindlayer's
changes. The signed-bundle task checks for all four files in the base module.
[Apache license text](https://www.apache.org/licenses/LICENSE-2.0.txt) · [Gemma agreement copy](https://gemma.ai/resources/terms.md.txt) · [Gemma use policy copy](https://gemma.ai/resources/prohibited-use.md.txt)

## Before Play distribution

- Recover the missing publisher and converter records listed in the ledger.
  For OCR, retain the workflow revision, dispatch inputs, source archive
  SHA-256 values, and output hashes for the actual build.
- Verify model-specific license copies, notices, and modification attribution
  in the exact bundle. Use the [tester agreement and enrollment steps](../project/PLAY_INTERNAL_TESTER_TERMS.md)
  to provide the required materials and obtain acceptance before track access.
  [Gemma 4 license](https://gemma.ai/resources/apache-2/) · [EmbeddingGemma terms](https://gemma.ai/resources/terms/#31-distribution-and-redistribution)
- Run `scripts/validate-model-provenance.ps1 -RequireComplete` after building
  with the verified cache. The gate currently fails with `releaseReady: false`.
  Google Play's internal track distributes the bundle to testers. Use the
  [signed-bundle verification and test flow](../project/RELEASE.md#3-uploading-to-the-play-console)
  once the evidence is complete. [Play internal testing](https://support.google.com/googleplay/android-developer/answer/9845334)

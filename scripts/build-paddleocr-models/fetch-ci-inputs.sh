#!/usr/bin/env bash
set -euo pipefail

# Run from the repository root in GitHub Actions. These are the upstream
# archives and dictionary verified in docs/models/PLAY_MODEL_PROVENANCE.md.
mkdir -p paddle-src tflite-out/provenance
receipt=tflite-out/provenance/inputs.tsv
printf 'file\tsha256\tbytes\tsource_url\tpublisher_revision\n' > "$receipt"

download_checked() {
    local file="$1" sha="$2" url="$3" revision="$4" bytes
    curl --fail --silent --show-error --location --retry 3 --retry-all-errors \
        --connect-timeout 15 --max-time 420 --output "paddle-src/$file" "$url"
    printf '%s  %s\n' "$sha" "paddle-src/$file" | sha256sum --check
    bytes=$(wc -c < "paddle-src/$file")
    printf '%s\t%s\t%s\t%s\t%s\n' "$file" "$sha" "$bytes" "$url" "$revision" >> "$receipt"
}

revision=33cbdd9deb2e00f61e7966db70669b249c005a37
download_checked ppocrv5_dict.txt \
    d1979e9f794c464c0d2e0b70a7fe14dd978e9dc644c0e71f14158cdf8342af1b \
    "https://raw.githubusercontent.com/PaddlePaddle/PaddleOCR/$revision/ppocr/utils/dict/ppocrv5_dict.txt" "$revision"

base=https://paddle-model-ecology.bj.bcebos.com/paddlex/official_inference_model/paddle3.0.0
download_checked PP-OCRv5_mobile_det_infer.tar \
    50446e5d01ac2a73d5319c89513281f6578414c888c602f9af13f93feefffc58 \
    "$base/PP-OCRv5_mobile_det_infer.tar" 0d63e78e2b680928f6b1747d76a08db6e645efb7
download_checked PP-OCRv5_mobile_rec_infer.tar \
    566b9512b34e34a9f0db54d87b51fa5a0b9ed2cf1ab7e49728cc0b8b5a64f414 \
    "$base/PP-OCRv5_mobile_rec_infer.tar" 682f20538d8c086cb2128e5cfac775e6c4904e85
download_checked PP-LCNet_x0_25_textline_ori_infer.tar \
    268d9aea61461c3d4a5a32752e5b920e8af2ee0a002362f6ba5cd39638fa2c3a \
    "$base/PP-LCNet_x0_25_textline_ori_infer.tar" 4c2929737c2f1f426581709b824209c08af063a9

for model in PP-OCRv5_mobile_det_infer PP-OCRv5_mobile_rec_infer PP-LCNet_x0_25_textline_ori_infer; do
    tar -xf "paddle-src/$model.tar" -C paddle-src
    sha256sum "paddle-src/$model/inference.json" "paddle-src/$model/inference.pdiparams"
done > tflite-out/provenance/converter-inputs.sha256

# `:gemma_embed_model` — EmbeddingGemma 2 on-demand pack

Standard Play Asset Delivery pack for the EmbeddingGemma 2 Text 270M
container and its embedded tokenizer.

## Why the name is `gemma_embed_model` and not `embeddinggemma_model`

The module was originally `:embeddinggemma_model`. It was renamed because
AGP 9.x's `AssetPackPreBundleTask` filters per-pack asset directories with a
**substring** check on the pack name (see `AssetPackPreBundleTask.kt:73`):

```kotlin
assetPack.absolutePath.contains(
    assetPackName + File.separator + "src" + File.separator + "main" + File.separator + "assets"
)
```

`embeddinggemma_model\src\main\assets` *contains* the substring
`gemma_model\src\main\assets`, so when AGP iterated for the `gemma_model`
pack the filter matched BOTH packs. The two paths got joined with
`File.pathSeparator` (`;` on Windows) and passed to `java.nio.file.Paths.get()`,
which fails on Windows because `;` is illegal in a single path and the second
path's drive-letter `:` is at an illegal index:

    java.nio.file.InvalidPathException: Illegal char <:> at index 49:
    G:\...\gemma_model\src\main\assets;G:\...\embeddinggemma_model\src\main\assets

The rename to `gemma_embed_model` breaks the suffix collision —
`gemma_embed_model` no longer contains `gemma_model` as a substring (the `e`
of `embed` interrupts the match).

Worth filing upstream against AGP: the filter should compare the parent
directory name exactly, not do a substring `contains` on the full path.

## What ships here

- `src/main/assets/embeddinggemma-2-text-270m.litertlm` — publisher model container,
  staged from the model cache.
- `src/main/assets/embedding_model_integrity.json` — committed SHA-256 pin,
  checked before bundling and again before loading the model.

See the [publisher and cache instructions](../docs/models/DEV_MODELS.md#embeddinggemma-2-text-270m)
for local setup.

## Why the empty `assets/.gitkeep`

The `assets/` directory must exist at build time even when no model files are
present locally. Without it, AGP's `:app:assetPackReleasePreBundleTask` fails
with *"path does not exist"* and breaks the release AAB build in CI.

The `.gitkeep` file content is **intentionally identical across all four asset
pack modules**.
bundletool's `EntryClashValidator` runs across the assembled bundle and
rejects entries at the same relative path that differ in byte content. Keep
this file in sync with the other packs' `.gitkeep` or `:app:packageDebugBundle`
will fail.

## Do not commit

Do not commit any `.tflite`, `.spm.model`, or other model artifacts in `assets/`.

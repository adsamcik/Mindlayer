package com.adsamcik.mindlayer.service.engine

import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.EmbeddingEngine as NativeEmbeddingEngine
import com.google.ai.edge.litertlm.EmbeddingEngineConfig
import com.google.ai.edge.litertlm.EmbeddingOptions
import com.google.ai.edge.litertlm.InputData
import com.google.ai.edge.litertlm.LiteRtLmJniException

/** Runs the published EmbeddingGemma 2 container with its own native tokenizer and encoder. */
internal class LiteRtLmEmbeddingRunner(
    modelPath: String,
    accelerator: String,
    maxInputTokens: Int,
    cacheDir: String,
) : LiteRtRunner {
    private val engine = NativeEmbeddingEngine(
        EmbeddingEngineConfig(
            modelPath = modelPath,
            backend = if (accelerator == "GPU") Backend.GPU() else Backend.CPU(),
            cacheDir = cacheDir,
            maxInputLength = maxInputTokens,
        ),
    ).apply { initialize() }

    fun runText(text: String, dim: Int, normalize: Boolean): FloatArray =
        engine.computeEmbedding(
            listOf(InputData.Text(text)),
            EmbeddingOptions(outputSize = dim, normalize = normalize),
        ).embedding.also { vector ->
            check(vector.size == dim && vector.all(Float::isFinite)) {
                "EmbeddingGemma 2 returned an invalid vector"
            }
        }

    fun runTextFittingModel(text: String, dim: Int, normalize: Boolean): EmbeddedText {
        var input = text
        for (attempt in 0..5) {
            try {
                val vector = runText(input, dim, normalize)
                // LiteRT-LM 0.20.1 exposes the vector without token counts in Kotlin.
                return EmbeddedText(vector, tokenCount = 0, truncated = input.length < text.length)
            } catch (error: LiteRtLmJniException) {
                if (attempt == 5) throw error
                input = shorterEmbeddingInput(input, error.message, firstRetry = attempt == 0) ?: throw error
            }
        }
        error("Embedding retries exhausted")
    }

    override fun runEmbedding(inputIds: IntArray, attentionMask: IntArray): FloatArray =
        error("EmbeddingGemma 2 accepts text through the LiteRT-LM Kotlin API")

    override fun close() {
        if (engine.isInitialized()) engine.close()
    }

}

private val embeddingInputOverflow = Regex(
    """Input sequence length \(([0-9]+)\) exceeds maximum supported signature length \(([0-9]+)\)""",
)

internal fun shorterEmbeddingInput(input: String, runtimeError: String?, firstRetry: Boolean): String? {
    val overflow = embeddingInputOverflow.find(runtimeError.orEmpty()) ?: return null
    val actual = overflow.groupValues[1].toIntOrNull() ?: return null
    val maximum = overflow.groupValues[2].toIntOrNull() ?: return null
    val codePoints = input.codePointCount(0, input.length)
    if (maximum < 1 || actual <= maximum || codePoints <= 1) return null

    // Keep near-limit inputs intact as far as possible. Repeated overflow
    // indicates uneven token density, so subsequent retries shrink faster.
    val upper = if (firstRetry) codePoints - 1 else codePoints / 2
    val shorter = (codePoints.toLong() * maximum / actual).toInt().coerceIn(1, upper)
    return input.substring(0, input.offsetByCodePoints(0, shorter))
}

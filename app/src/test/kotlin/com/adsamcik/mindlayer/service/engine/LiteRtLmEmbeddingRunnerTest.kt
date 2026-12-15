package com.adsamcik.mindlayer.service.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiteRtLmEmbeddingRunnerTest {
    @Test
    fun nativeOverflowRetriesWithAProportionateUnicodePrefix() {
        val text = "☕🍵".repeat(1_500)
        val error = "Input sequence length (2049) exceeds maximum supported signature length (2048)."
        assertEquals(
            text.substring(0, text.offsetByCodePoints(0, 2_998)),
            shorterEmbeddingInput(text, error, firstRetry = true),
        )
        assertEquals(
            text.substring(0, text.offsetByCodePoints(0, 1_500)),
            shorterEmbeddingInput(text, error, firstRetry = false),
        )
    }

    @Test
    fun unrelatedNativeFailurePropagatesWithoutRetry() {
        assertNull(shorterEmbeddingInput("coffee", "Native model failed", firstRetry = true))
    }
}

package com.adsamcik.mindlayer

import android.os.Parcelable
import kotlinx.parcelize.Parcelize

/** [tokenCount] is zero when the embedding runtime does not expose a count. */
@Parcelize
data class EmbeddingItemMetadata(
    val tag: String? = null,
    val tokenCount: Int,
    val truncated: Boolean,
) : Parcelable

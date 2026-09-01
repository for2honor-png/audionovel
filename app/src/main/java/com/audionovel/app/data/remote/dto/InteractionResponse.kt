package com.audionovel.app.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * `Interaction` resource returned by `POST /v1beta/interactions`.
 *
 * Only the fields M2 needs are typed: [status] and [usage]. The generated audio lives
 * somewhere inside [steps] as a `type == "audio"` block — the exact `Step` nesting is
 * not verbatim-documented (the API is Beta), so [steps] is kept as a raw [JsonElement]
 * and walked by `AudioBlockExtractor`. `Json` is configured `ignoreUnknownKeys = true`,
 * so the many other response fields are simply dropped.
 */
@Serializable
data class InteractionResponse(
    val id: String? = null,
    val status: String? = null,
    val model: String? = null,
    val steps: JsonElement? = null,
    val usage: Usage? = null,
) {
    @Serializable
    data class Usage(
        @SerialName("total_input_tokens") val totalInputTokens: Int = 0,
        @SerialName("total_output_tokens") val totalOutputTokens: Int = 0,
        @SerialName("total_tokens") val totalTokens: Int = 0,
        @SerialName("total_cached_tokens") val totalCachedTokens: Int = 0,
        @SerialName("total_thought_tokens") val totalThoughtTokens: Int = 0,
        @SerialName("total_tool_use_tokens") val totalToolUseTokens: Int = 0,
    )

    companion object {
        /** `status` values that mean the interaction finished successfully. */
        val COMPLETED_STATUSES = setOf("completed", "succeeded")
    }
}

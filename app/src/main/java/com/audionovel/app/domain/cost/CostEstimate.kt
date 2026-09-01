package com.audionovel.app.domain.cost

/**
 * A pre-generation cost guess for a span of text: the token counts [CostEstimator]
 * derived from a word count, and the [usd] they imply via [CostCalculator]. Rough by
 * design — surfaced in the UI as "~\$X".
 */
data class CostEstimate(
    val inputTokens: Int,
    val outputTokens: Int,
    val usd: Double,
)

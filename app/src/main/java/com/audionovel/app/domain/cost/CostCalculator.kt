package com.audionovel.app.domain.cost

/**
 * Turns token counts into US dollars, using the Gemini TTS preview pricing fixed by
 * the brief: **input × \$1 / 1M tokens + output × \$20 / 1M tokens**.
 *
 * Used two ways:
 * - **actual** cost after a call — from `usage.total_input_tokens` /
 *   `usage.total_output_tokens` on the Interactions API response;
 * - inside [CostEstimator] for the **estimate** shown before generation.
 */
object CostCalculator {

    const val INPUT_USD_PER_MILLION_TOKENS: Double = 1.0
    const val OUTPUT_USD_PER_MILLION_TOKENS: Double = 20.0

    private const val MILLION = 1_000_000.0

    fun cost(inputTokens: Int, outputTokens: Int): Double =
        inputTokens / MILLION * INPUT_USD_PER_MILLION_TOKENS +
            outputTokens / MILLION * OUTPUT_USD_PER_MILLION_TOKENS
}

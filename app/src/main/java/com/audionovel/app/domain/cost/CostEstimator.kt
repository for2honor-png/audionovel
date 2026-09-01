package com.audionovel.app.domain.cost

import kotlin.math.ceil

/**
 * Estimates the token cost of narrating a span of text **before** any API call, from its
 * word count alone. Deliberately approximate — see `docs/architecture.md` §2.9.
 *
 * - input tokens ≈ words × 1.3 (via [INPUT_TOKENS_PER_100_WORDS] to keep the arithmetic
 *   exact)
 * - output tokens ≈ audioSeconds × [AUDIO_TOKENS_PER_SECOND] — Gemini bills generated
 *   audio at 32 tokens/second — where audioSeconds ≈ words ÷ (wordsPerMinute ÷ 60)
 * - narration pace: [WORDS_PER_MINUTE_EN] English, [WORDS_PER_MINUTE_AR] Arabic (Arabic
 *   reads a little slower, so the same word count implies more audio)
 *
 * The actual cost after a call comes from [CostCalculator] fed with the real
 * `usageMetadata` token counts, not from this class.
 */
class CostEstimator {

    fun estimate(wordCount: Int, language: String): CostEstimate {
        require(wordCount >= 0) { "wordCount must be >= 0, was $wordCount" }

        val wordsPerMinute =
            if (language.trim().startsWith("ar", ignoreCase = true)) {
                WORDS_PER_MINUTE_AR
            } else {
                WORDS_PER_MINUTE_EN
            }

        val audioSeconds = wordCount.toDouble() * SECONDS_PER_MINUTE / wordsPerMinute
        val outputTokens = ceil(audioSeconds * AUDIO_TOKENS_PER_SECOND).toInt()
        val inputTokens = ceil(wordCount.toDouble() * INPUT_TOKENS_PER_100_WORDS / 100).toInt()

        return CostEstimate(
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            usd = CostCalculator.cost(inputTokens, outputTokens),
        )
    }

    companion object {
        /** ≈ 1.3 input tokens per word, expressed per-100 so the multiply stays exact. */
        const val INPUT_TOKENS_PER_100_WORDS: Int = 130
        const val AUDIO_TOKENS_PER_SECOND: Int = 32
        const val WORDS_PER_MINUTE_EN: Int = 150
        const val WORDS_PER_MINUTE_AR: Int = 130

        private const val SECONDS_PER_MINUTE: Int = 60
    }
}

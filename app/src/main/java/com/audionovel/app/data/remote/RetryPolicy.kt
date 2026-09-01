package com.audionovel.app.data.remote

/**
 * Exponential-backoff parameters for the TTS client. Defaults are the brief's:
 * up to 5 attempts, backoff `1s → 2s → 4s → 8s` (before attempts 2–5), full jitter,
 * capped at 32s.
 */
data class RetryPolicy(
    val maxAttempts: Int = 5,
    val baseDelayMs: Long = 1_000,
    val factor: Double = 2.0,
    val maxDelayMs: Long = 32_000,
    val jitter: Boolean = true,
) {
    init {
        require(maxAttempts >= 1) { "maxAttempts must be >= 1, was $maxAttempts" }
        require(baseDelayMs >= 0) { "baseDelayMs must be >= 0, was $baseDelayMs" }
        require(factor >= 1.0) { "factor must be >= 1.0, was $factor" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs ($maxDelayMs) < baseDelayMs ($baseDelayMs)" }
    }
}

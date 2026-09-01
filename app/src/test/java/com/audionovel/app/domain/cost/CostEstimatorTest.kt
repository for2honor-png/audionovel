package com.audionovel.app.domain.cost

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CostEstimatorTest {

    private val estimator = CostEstimator()

    @Test
    fun `estimate stays consistent with CostCalculator`() {
        val e = estimator.estimate(wordCount = 525, language = "en")
        assertEquals(CostCalculator.cost(e.inputTokens, e.outputTokens), e.usd, 1e-12)
    }

    @Test
    fun `known english figures`() {
        // 500 words @ 150 wpm = 200 s of audio @ 32 tok/s = 6400 output tokens;
        // input = ceil(500 * 1.30) = 650
        val e = estimator.estimate(wordCount = 500, language = "en")
        assertEquals(650, e.inputTokens)
        assertEquals(6_400, e.outputTokens)
    }

    @Test
    fun `token counts scale linearly with word count`() {
        val small = estimator.estimate(500, "en")
        val big = estimator.estimate(1_000, "en")
        assertEquals(2 * small.inputTokens, big.inputTokens)
        assertEquals(2 * small.outputTokens, big.outputTokens)
    }

    @Test
    fun `arabic is read slower so the same words imply more audio tokens`() {
        val ar = estimator.estimate(500, "ar")
        val en = estimator.estimate(500, "en")
        assertTrue(ar.outputTokens > en.outputTokens)
        assertEquals(en.inputTokens, ar.inputTokens) // input side is language-independent
    }

    @Test
    fun `empty text estimates to zero cost`() {
        val e = estimator.estimate(0, "en")
        assertEquals(0, e.inputTokens)
        assertEquals(0, e.outputTokens)
        assertEquals(0.0, e.usd, 1e-12)
    }
}

package com.audionovel.app.domain.cost

import org.junit.Assert.assertEquals
import org.junit.Test

class CostCalculatorTest {

    @Test
    fun `one million input tokens costs one dollar`() {
        assertEquals(1.0, CostCalculator.cost(1_000_000, 0), 1e-9)
    }

    @Test
    fun `one million output tokens costs twenty dollars`() {
        assertEquals(20.0, CostCalculator.cost(0, 1_000_000), 1e-9)
    }

    @Test
    fun `mixed tokens follow the brief formula`() {
        // 500k input = $0.50, 250k output = $5.00
        assertEquals(5.5, CostCalculator.cost(500_000, 250_000), 1e-9)
    }

    @Test
    fun `zero tokens cost nothing`() {
        assertEquals(0.0, CostCalculator.cost(0, 0), 1e-9)
    }
}

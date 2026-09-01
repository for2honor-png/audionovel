package com.audionovel.app.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

/**
 * Pure tests for [retryWithBackoff] — no network. The delay function is stubbed to
 * record durations instead of waiting, so the whole suite runs instantly.
 */
class BackoffRetryTest {

    private val alwaysRetry: (Throwable) -> Boolean = { true }
    private val neverRetry: (Throwable) -> Boolean = { false }

    @Test
    fun `retries until maxAttempts then rethrows the last failure`() = runTest {
        var calls = 0
        val delays = mutableListOf<Long>()
        val boom = IOException("boom")

        val error = runCatching {
            retryWithBackoff(
                policy = RetryPolicy(maxAttempts = 3, jitter = false),
                isRetryable = alwaysRetry,
                delayFn = { delays += it },
            ) {
                calls++
                throw boom
            }
        }.exceptionOrNull()

        assertSame(boom, error)
        assertEquals(3, calls)
        assertEquals(2, delays.size)
    }

    @Test
    fun `returns as soon as the block succeeds`() = runTest {
        var calls = 0
        val delays = mutableListOf<Long>()

        val result = retryWithBackoff(
            policy = RetryPolicy(maxAttempts = 5, jitter = false),
            isRetryable = alwaysRetry,
            delayFn = { delays += it },
        ) {
            calls++
            if (calls < 2) throw IOException("transient") else "ok"
        }

        assertEquals("ok", result)
        assertEquals(2, calls)
        assertEquals(1, delays.size)
    }

    @Test
    fun `does not retry a non-retryable failure`() = runTest {
        var calls = 0
        val delays = mutableListOf<Long>()

        val error = runCatching {
            retryWithBackoff(
                policy = RetryPolicy(maxAttempts = 5),
                isRetryable = neverRetry,
                delayFn = { delays += it },
            ) {
                calls++
                throw IllegalStateException("nope")
            }
        }.exceptionOrNull()

        assertTrue(error is IllegalStateException)
        assertEquals(1, calls)
        assertTrue(delays.isEmpty())
    }

    @Test
    fun `never retries coroutine cancellation`() = runTest {
        var calls = 0

        val error = runCatching {
            retryWithBackoff(
                policy = RetryPolicy(maxAttempts = 5),
                isRetryable = alwaysRetry,
                delayFn = { },
            ) {
                calls++
                throw CancellationException("cancelled")
            }
        }.exceptionOrNull()

        assertTrue(error is CancellationException)
        assertEquals(1, calls)
    }

    @Test
    fun `backoff without jitter grows exponentially and caps at maxDelay`() = runTest {
        val delays = mutableListOf<Long>()

        runCatching {
            retryWithBackoff(
                policy = RetryPolicy(
                    maxAttempts = 6,
                    baseDelayMs = 1_000,
                    factor = 2.0,
                    maxDelayMs = 5_000,
                    jitter = false,
                ),
                isRetryable = alwaysRetry,
                delayFn = { delays += it },
            ) { throw RuntimeException() }
        }

        assertEquals(listOf(1_000L, 2_000L, 4_000L, 5_000L, 5_000L), delays)
    }

    @Test
    fun `full jitter scales the capped delay by random`() = runTest {
        val delays = mutableListOf<Long>()

        runCatching {
            retryWithBackoff(
                policy = RetryPolicy(
                    maxAttempts = 4,
                    baseDelayMs = 1_000,
                    factor = 2.0,
                    maxDelayMs = 32_000,
                    jitter = true,
                ),
                isRetryable = alwaysRetry,
                random = { 0.25 },
                delayFn = { delays += it },
            ) { throw RuntimeException() }
        }

        // capped delays 1000, 2000, 4000 each scaled by 0.25
        assertEquals(listOf(250L, 500L, 1_000L), delays)
    }

    @Test
    fun `honours Retry-After when it exceeds the computed backoff`() = runTest {
        val delays = mutableListOf<Long>()

        runCatching {
            retryWithBackoff(
                policy = RetryPolicy(
                    maxAttempts = 3,
                    baseDelayMs = 1_000,
                    factor = 2.0,
                    maxDelayMs = 32_000,
                    jitter = false,
                ),
                isRetryable = alwaysRetry,
                retryAfterMs = { 5_000L },
                delayFn = { delays += it },
            ) { throw RuntimeException() }
        }

        assertEquals(listOf(5_000L, 5_000L), delays)
    }
}

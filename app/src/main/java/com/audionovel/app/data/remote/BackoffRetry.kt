package com.audionovel.app.data.remote

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.math.pow

/**
 * Runs [block], retrying while [isRetryable] says the failure is transient, up to
 * [RetryPolicy.maxAttempts] total tries. Between tries it waits an exponentially growing
 * delay with full jitter (`random() × computed`), capped at [RetryPolicy.maxDelayMs]; a
 * larger [retryAfterMs] (from a `Retry-After` header) wins.
 *
 * [delayFn] and [random] are injectable so tests run on a recorded delay sequence with
 * no real waiting. Coroutine cancellation is never retried. Rethrows the last failure
 * once attempts are exhausted or the failure is not retryable.
 */
suspend fun <T> retryWithBackoff(
    policy: RetryPolicy,
    isRetryable: (Throwable) -> Boolean,
    retryAfterMs: (Throwable) -> Long? = { null },
    random: () -> Double = Math::random,
    delayFn: suspend (Long) -> Unit = { delay(it) },
    block: suspend () -> T,
): T {
    var attempt = 0
    while (true) {
        attempt++
        try {
            return block()
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            if (attempt >= policy.maxAttempts || !isRetryable(t)) throw t
            delayFn(backoffDelayMs(policy, attempt, random, retryAfterMs(t)))
        }
    }
}

/**
 * Delay before the retry that follows a failed attempt number [attempt] (1-based):
 * `min(base × factor^(attempt-1), maxDelay)`, times `random()` if jitter is on, then
 * raised to [retryAfterMs] if that is larger, all clamped to `[0, maxDelay]`.
 */
internal fun backoffDelayMs(
    policy: RetryPolicy,
    attempt: Int,
    random: () -> Double,
    retryAfterMs: Long?,
): Long {
    val exponential = policy.baseDelayMs * policy.factor.pow(attempt - 1)
    val capped = min(exponential, policy.maxDelayMs.toDouble())
    val jittered = if (policy.jitter) capped * random() else capped
    val computed = jittered.toLong().coerceIn(0, policy.maxDelayMs)
    return maxOf(computed, (retryAfterMs ?: 0L)).coerceIn(0, policy.maxDelayMs)
}

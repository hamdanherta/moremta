package com.moremta.app.security

/**
 * Rate limiter anti brute-force sesuai PROTOCOL.md §4.4:
 * - Maks 5 percobaan gagal berturut-turut -> blokir 5 menit (300 detik).
 * - Cakupan ganda: per (clientId / remoteIp) DAN global.
 */
class AuthRateLimiter(
    private val maxFailures: Int = 5,
    private val lockoutDurationMs: Long = 300_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private data class Bucket(
        var failures: Int = 0,
        var lockedUntilMs: Long = 0L,
    )

    private val perKey = mutableMapOf<String, Bucket>()
    private val globalBucket = Bucket()

    @Synchronized
    fun checkRetryAfterSeconds(clientId: String, remoteIp: String): Int {
        val now = clockMs()
        val keys = listOfNotNull(
            clientId.takeIf { it.isNotBlank() }?.let { "id:$it" },
            remoteIp.takeIf { it.isNotBlank() }?.let { "ip:$it" },
        )
        var maxWaitMs = remainingLockMs(globalBucket, now)
        for (k in keys) {
            val b = perKey[k] ?: continue
            val wait = remainingLockMs(b, now)
            if (wait > maxWaitMs) maxWaitMs = wait
        }
        return if (maxWaitMs <= 0L) 0 else ((maxWaitMs + 999L) / 1000L).toInt()
    }

    @Synchronized
    fun recordFailure(clientId: String, remoteIp: String): Int {
        val now = clockMs()
        increment(globalBucket, now)
        val keys = listOfNotNull(
            clientId.takeIf { it.isNotBlank() }?.let { "id:$it" },
            remoteIp.takeIf { it.isNotBlank() }?.let { "ip:$it" },
        )
        for (k in keys) {
            val b = perKey.getOrPut(k) { Bucket() }
            increment(b, now)
        }
        return checkRetryAfterSeconds(clientId, remoteIp)
    }

    @Synchronized
    fun recordSuccess(clientId: String, remoteIp: String) {
        globalBucket.failures = 0
        globalBucket.lockedUntilMs = 0L
        if (clientId.isNotBlank()) perKey.remove("id:$clientId")
        if (remoteIp.isNotBlank()) perKey.remove("ip:$remoteIp")
    }

    private fun remainingLockMs(bucket: Bucket, now: Long): Long {
        if (bucket.lockedUntilMs <= 0L) return 0L
        if (now >= bucket.lockedUntilMs) {
            bucket.failures = 0
            bucket.lockedUntilMs = 0L
            return 0L
        }
        return bucket.lockedUntilMs - now
    }

    private fun increment(bucket: Bucket, now: Long) {
        if (bucket.lockedUntilMs > 0L && now >= bucket.lockedUntilMs) {
            bucket.failures = 0
            bucket.lockedUntilMs = 0L
        }
        bucket.failures += 1
        if (bucket.failures >= maxFailures) {
            bucket.lockedUntilMs = now + lockoutDurationMs
        }
    }
}

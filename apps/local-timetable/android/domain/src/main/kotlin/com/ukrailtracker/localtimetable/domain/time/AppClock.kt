package com.ukrailtracker.localtimetable.domain.time

import java.time.Instant

/**
 * Central application clock (KDD-012 / SCRUM-114).
 *
 * Defaults to real system time (`anchor == null`, `rate == 1.0`) in production.
 * In debug/simulator builds, an OkHttp interceptor updates this clock from the
 * `X-Simulated-Clock: <epochMs>; rate=<multiplier>` response header and resets
 * it immediately when the header is absent.
 */
object AppClock {
    private data class Anchor(
        val serverMs: Long,
        val localMs: Long,
        val rate: Double,
    )

    @Volatile
    private var anchor: Anchor? = null

    /** Local wall-clock source; swappable in pure-JVM tests. */
    @Volatile
    internal var localNowMs: () -> Long = { System.currentTimeMillis() }

    /** Current epoch milliseconds (simulated when anchored, else system time). */
    fun now(): Long {
        val local = localNowMs()
        val current = anchor ?: return local
        return current.serverMs + ((local - current.localMs) * current.rate).toLong()
    }

    /** Current [Instant] derived from [now]. */
    fun instant(): Instant = Instant.ofEpochMilli(now())

    /** True while synced to a simulated server clock header. */
    fun isSimulated(): Boolean = anchor != null

    /** Current playback multiplier (`1.0` when not simulated). */
    fun rate(): Double = anchor?.rate ?: 1.0

    /**
     * Update or reset the simulated clock from an `X-Simulated-Clock` header value.
     * Passing `null`, blank, or an unparseable value immediately resets to real time.
     */
    fun syncFromHeader(headerValue: String?) {
        val parsed = parseHeader(headerValue)
        if (parsed == null) {
            reset()
        } else {
            anchor = Anchor(
                serverMs = parsed.first,
                localMs = localNowMs(),
                rate = parsed.second,
            )
        }
    }

    /** Reset immediately to real system time. */
    fun reset() {
        anchor = null
    }

    /** Parse `<epochMs>; rate=<multiplier>` into `(epochMs, rate)`. */
    fun parseHeader(headerValue: String?): Pair<Long, Double>? {
        if (headerValue.isNullOrBlank()) return null
        val parts = headerValue.split(";")
        val epochMs = parts.firstOrNull()?.trim()?.toLongOrNull() ?: return null
        var rate = 1.0
        for (part in parts.drop(1)) {
            val trimmed = part.trim()
            if (trimmed.startsWith("rate=", ignoreCase = true)) {
                val parsedRate = trimmed.substringAfter("=").trim().toDoubleOrNull()
                if (parsedRate != null && parsedRate >= 0.0 && parsedRate.isFinite()) {
                    rate = parsedRate
                }
            }
        }
        return epochMs to rate
    }
}

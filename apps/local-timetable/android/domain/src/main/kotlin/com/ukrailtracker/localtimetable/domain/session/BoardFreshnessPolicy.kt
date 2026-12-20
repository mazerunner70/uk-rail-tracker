package com.ukrailtracker.localtimetable.domain.session

import java.time.Duration
import java.time.ZonedDateTime

object BoardFreshnessPolicy {

    const val STALE_AFTER_MS = 90_000L

    fun choose(
        fromCacheAwaitingLive: Boolean,
        lastRefreshFailed: Boolean,
        receivedAt: ZonedDateTime,
        now: ZonedDateTime,
        previousState: Freshness?,
    ): FreshnessView {
        val ageMs = ageMs(receivedAt, now)
        val state = when {
            fromCacheAwaitingLive -> Freshness.Cached
            lastRefreshFailed || ageMs > STALE_AFTER_MS -> Freshness.Stale
            else -> Freshness.Live
        }
        return FreshnessView(
            state = state,
            shortAge = shortAge(ageMs),
            spokenAge = spokenAge(ageMs),
            announce = announce(previousState, state),
        )
    }

    fun ageMs(receivedAt: ZonedDateTime, now: ZonedDateTime): Long {
        val elapsed = Duration.between(receivedAt, now).toMillis()
        return if (elapsed < 0L) 0L else elapsed
    }

    fun shortAge(ageMs: Long): String {
        val seconds = ageMs / 1_000L
        return when {
            seconds < 60L -> "$seconds s"
            seconds < 3_600L -> "${seconds / 60L} min"
            else -> "${seconds / 3_600L} h"
        }
    }

    fun spokenAge(ageMs: Long): String {
        val seconds = ageMs / 1_000L
        return when {
            seconds < 60L -> "$seconds seconds ago"
            seconds < 3_600L -> "${seconds / 60L} minutes ago"
            else -> "${seconds / 3_600L} hours ago"
        }
    }

    private fun announce(previous: Freshness?, next: Freshness): Freshness? = when {
        next == Freshness.Stale && previous != Freshness.Stale -> Freshness.Stale
        next == Freshness.Live && previous == Freshness.Stale -> Freshness.Live
        else -> null
    }
}

package com.ukrailtracker.localtimetable.data.cache

/**
 * Process-scoped set of Station codes whose disruption chip was closed.
 */
open class ChipDismissalStore {
    private val dismissed = linkedSetOf<String>()

    @Synchronized
    open fun dismiss(crs: String) {
        dismissed += crs.trim().uppercase()
    }

    @Synchronized
    open fun isDismissed(crs: String): Boolean = crs.trim().uppercase() in dismissed
}

package com.ukrailtracker.localtimetable.data.local.datastore

internal object FavouritesOrder {
    const val ORDERED_SEPARATOR = "\n"

    fun normalise(crs: String): String = crs.trim().uppercase()

    fun alphabetical(legacy: Collection<String>): List<String> =
        legacy.map(::normalise).filter { it.isNotBlank() }.distinct().sorted()

    fun newestFirst(legacy: Collection<String>, orderedRaw: String?): List<String> {
        val parsed = parseOrdered(orderedRaw)
        if (parsed != null) return parsed
        return alphabetical(legacy)
    }

    fun parseOrdered(raw: String?): List<String>? {
        if (raw == null) return null
        return raw.split(ORDERED_SEPARATOR)
            .map(::normalise)
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun encode(ordered: List<String>): String =
        ordered.map(::normalise).filter { it.isNotBlank() }.distinct().joinToString(ORDERED_SEPARATOR)

    fun afterAdd(legacy: Collection<String>, orderedRaw: String?, crs: String): Pair<Set<String>, List<String>> {
        val code = normalise(crs)
        val nextLegacy = alphabetical(legacy).toMutableSet()
        if (code.isNotBlank()) nextLegacy.add(code)
        val current = newestFirst(legacy, orderedRaw).toMutableList()
        if (code.isNotBlank() && code !in current) {
            current.add(0, code)
        }
        return nextLegacy to current.filter { it in nextLegacy }
    }

    fun afterRemove(legacy: Collection<String>, orderedRaw: String?, crs: String): Pair<Set<String>, List<String>> {
        val code = normalise(crs)
        val nextLegacy = alphabetical(legacy).toMutableSet()
        nextLegacy.remove(code)
        val current = newestFirst(legacy, orderedRaw).filter { it != code && it in nextLegacy }
        return nextLegacy to current
    }

    fun afterToggle(legacy: Collection<String>, orderedRaw: String?, crs: String): Triple<Set<String>, List<String>, Boolean> {
        val code = normalise(crs)
        val present = alphabetical(legacy).contains(code)
        return if (present) {
            val (nextLegacy, ordered) = afterRemove(legacy, orderedRaw, code)
            Triple(nextLegacy, ordered, false)
        } else {
            val (nextLegacy, ordered) = afterAdd(legacy, orderedRaw, code)
            Triple(nextLegacy, ordered, true)
        }
    }

    fun afterReplaceAll(crsList: Collection<String>): Pair<Set<String>, List<String>> {
        val next = crsList.map(::normalise).filter { it.isNotBlank() }.distinct()
        return next.toSet() to next
    }

    fun afterMove(legacy: Collection<String>, orderedRaw: String?, fromIndex: Int, toIndex: Int): List<String> {
        val current = newestFirst(legacy, orderedRaw).toMutableList()
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
            return current
        }
        val item = current.removeAt(fromIndex)
        current.add(toIndex, item)
        return current
    }
}

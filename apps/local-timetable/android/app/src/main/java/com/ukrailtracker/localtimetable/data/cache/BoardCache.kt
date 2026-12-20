package com.ukrailtracker.localtimetable.data.cache

import com.ukrailtracker.localtimetable.domain.model.BoardAnswer
import com.ukrailtracker.localtimetable.domain.session.BoardCacheEntry
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import java.io.File
import java.time.ZonedDateTime

/**
 * One JSON file per Station under the given directory. No Room type.
 */
open class BoardCache(
    private val directory: File,
) {
    fun storageDirectory(): File = directory

    open fun peekCutover(crs: String): String? {
        val file = copyFile(crs)
        if (!file.isFile) return null
        return try {
            val entry = BoardCacheJson.decode(file.readText())
            LondonServiceDayClock.validCutover(entry.cutover)
        } catch (_: Exception) {
            null
        }
    }

    open fun read(crs: String, serviceDate: String): BoardCacheEntry? {
        ensureDirectory()
        deleteLeftoverTemps()
        val stem = stem(crs)
        val file = File(directory, "$stem.json")
        if (!file.isFile) return null
        val parsed = try {
            BoardCacheJson.decode(file.readText())
        } catch (_: Exception) {
            deleteCopy(file)
            return null
        }
        val valid = parsed.formatVersion == BoardCacheEntry.FORMAT_VERSION &&
            parsed.crs.trim().uppercase() == stem &&
            parsed.serviceDate == serviceDate
        if (!valid) {
            deleteCopy(file)
            return null
        }
        return parsed.copy(crs = stem)
    }

    open fun write(
        crs: String,
        serviceDate: String,
        answer: BoardAnswer,
        fetchedAt: ZonedDateTime,
        lastOpenedAt: ZonedDateTime = fetchedAt,
    ): Boolean {
        ensureDirectory()
        deleteLeftoverTemps()
        val stem = stem(crs)
        val target = File(directory, "$stem.json")
        val temp = File(directory, "$stem.json.tmp")
        val previous = if (target.isFile) target.readText() else null
        val entry = BoardCacheEntry(
            formatVersion = BoardCacheEntry.FORMAT_VERSION,
            crs = stem,
            serviceDate = serviceDate,
            cutover = LondonServiceDayClock.validCutover(answer.cutover),
            fetchedAt = fetchedAt,
            lastOpenedAt = lastOpenedAt,
            answer = answer,
        )
        return try {
            temp.writeText(BoardCacheJson.encode(entry))
            if (!temp.renameTo(target)) {
                deleteCopy(temp)
                restore(target, previous)
                return false
            }
            evictLeastRecentlyOpened()
            true
        } catch (_: Exception) {
            deleteCopy(temp)
            restore(target, previous)
            false
        }
    }

    open fun touch(crs: String, openedAt: ZonedDateTime): Boolean {
        ensureDirectory()
        deleteLeftoverTemps()
        val stem = stem(crs)
        val file = File(directory, "$stem.json")
        if (!file.isFile) return false
        val parsed = try {
            BoardCacheJson.decode(file.readText())
        } catch (_: Exception) {
            deleteCopy(file)
            return false
        }
        return write(
            crs = stem,
            serviceDate = parsed.serviceDate,
            answer = parsed.answer,
            fetchedAt = parsed.fetchedAt,
            lastOpenedAt = openedAt,
        )
    }

    fun completedCopyCount(): Int {
        ensureDirectory()
        return completedCopies().size
    }

    private fun restore(target: File, previous: String?) {
        if (previous != null && !target.isFile) {
            runCatching { target.writeText(previous) }
        }
    }

    private fun evictLeastRecentlyOpened() {
        val copies = completedCopies()
        if (copies.size <= MAX_STATIONS) return
        val ranked = copies.mapNotNull { file ->
            val opened = try {
                BoardCacheJson.decode(file.readText()).lastOpenedAt
            } catch (_: Exception) {
                deleteCopy(file)
                null
            } ?: return@mapNotNull null
            file to opened
        }.sortedBy { it.second }
        val extra = ranked.size - MAX_STATIONS
        ranked.take(extra.coerceAtLeast(0)).forEach { deleteCopy(it.first) }
    }

    private fun completedCopies(): List<File> =
        directory.listFiles()
            ?.filter { it.isFile && COPY_NAME.matches(it.name) }
            .orEmpty()

    private fun deleteLeftoverTemps() {
        directory.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".json.tmp") }
            ?.forEach { deleteCopy(it) }
    }

    private fun deleteCopy(file: File) {
        if (!file.exists()) return
        if (!file.delete() && file.exists()) return
    }

    private fun copyFile(crs: String): File = File(directory, "${stem(crs)}.json")

    private fun ensureDirectory() {
        if (!directory.exists()) directory.mkdirs()
    }

    companion object {
        const val MAX_STATIONS = 10
        const val DIRECTORY_NAME = "board-cache"
        private val COPY_NAME = Regex("^[A-Z]{3}\\.json$")

        fun stem(crs: String): String = crs.trim().uppercase()
    }
}

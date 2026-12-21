package com.ukrailtracker.localtimetable.ui.station

import com.ukrailtracker.localtimetable.domain.board.BoardMode
import com.ukrailtracker.localtimetable.domain.board.RowPhraseBuilder
import com.ukrailtracker.localtimetable.domain.model.BoardRowModel
import com.ukrailtracker.localtimetable.domain.model.RowStatus
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.session.ExpandState

object BoardRowMapper {

    fun map(
        row: BoardRowModel,
        stationsByCrs: Map<String, Station>,
        expansions: Map<String, ExpandState> = emptyMap(),
        pastStrip: Boolean = false,
    ): BoardRowUi {
        val placeCrs = if (row.mode == BoardMode.Arrivals) row.originCrs else row.destCrs
        val placeName = placeName(placeCrs, stationsByCrs)
        val cancelled = row.isCancelled ||
            row.status == RowStatus.Cancelled ||
            row.status == RowStatus.Deactivated
        val status = if (cancelled) RowStatus.Cancelled else row.status
        val guid = row.serviceGuid?.trim()?.takeIf { it.isNotEmpty() }
        val expanded = guid != null && expansions.containsKey(ExpandState.key(guid, row.runDate))
        return BoardRowUi(
            key = row.key,
            spokenPhrase = RowPhraseBuilder.phrase(row, placeName),
            scheduledLabel = clockLabel(row.scheduledHhmm),
            expectedLabel = row.expectedHhmm?.let(::clockLabel),
            delayLabel = delayLabel(status, row.delayMinutes),
            placeName = placeName,
            platformDisplay = row.platformDisplay,
            operatorName = row.operatorName,
            statusWord = statusWord(status),
            status = status,
            isCancelled = cancelled,
            callingHint = callingHint(row.callingHint, stationsByCrs),
            showChevron = guid != null && !cancelled,
            expanded = expanded && !cancelled,
            serviceGuid = guid,
            runDate = row.runDate,
            arrivalsFrom = row.mode == BoardMode.Arrivals,
            pastStrip = pastStrip,
        )
    }

    fun mapAll(
        rows: List<BoardRowModel>,
        stationsByCrs: Map<String, Station>,
        expansions: Map<String, ExpandState> = emptyMap(),
        pastStrip: Boolean = false,
    ): List<BoardRowUi> = rows.map { map(it, stationsByCrs, expansions, pastStrip) }

    fun callingHint(codes: List<String>, stationsByCrs: Map<String, Station>): String? {
        val names = codes.map { it.trim() }.filter { it.isNotEmpty() }.take(3).map { placeName(it, stationsByCrs) }
        if (names.isEmpty()) return null
        return "via ${names.joinToString(", ")}"
    }

    fun placeName(crs: String, stationsByCrs: Map<String, Station>): String {
        val name = stationsByCrs[crs.trim().uppercase()]?.name?.trim().orEmpty()
        return name.ifBlank { crs.trim().uppercase() }
    }

    fun clockLabel(hhmm: String): String {
        val digits = hhmm.filter { it in '0'..'9' }.padStart(4, '0').takeLast(4)
        return "${digits.take(2)}:${digits.drop(2)}"
    }

    private fun delayLabel(status: RowStatus, delayMinutes: Int?): String? {
        if (status != RowStatus.Delayed) return null
        val minutes = delayMinutes ?: return null
        if (minutes < 1) return null
        return "+$minutes"
    }

    private fun statusWord(status: RowStatus): String = when (status) {
        RowStatus.OnTime -> "On time"
        RowStatus.Delayed -> "Delayed"
        RowStatus.Scheduled -> "Scheduled"
        RowStatus.Cancelled, RowStatus.Deactivated -> "Cancelled"
    }
}

object StationInfoMapper {
    fun from(station: Station): StationInfoState {
        val operator = listOf(station.operatorName, station.operatorCode)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
            .ifBlank { "\u2014" }
        val address = buildList {
            addAll(station.addressLines.map { it.trim() }.filter { it.isNotEmpty() })
            station.postcode?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
        }.joinToString("\n").ifBlank { "\u2014" }
        val accessibility = buildList {
            station.accessibility.stepFreeCategory?.let { add("Step-free: $it") }
            station.accessibility.rampAvailable?.let {
                add(if (it) "Boarding ramp available" else "No boarding ramp listed")
            }
            station.accessibility.accessibleToiletsAvailable?.let {
                add(if (it) "Accessible toilets available" else "No accessible toilets listed")
            }
            station.accessibility.wheelchairsAvailable?.let {
                add(if (it) "Wheelchairs available" else "No station wheelchairs listed")
            }
            station.accessibility.tactilePaving?.let { add(it) }
        }.joinToString("\n").ifBlank { "\u2014" }
        return StationInfoState(
            code = station.crsCode.trim().uppercase(),
            operator = operator,
            address = address,
            accessibility = accessibility,
            stationMapUrl = station.stationMapUrl?.trim()?.takeIf { it.isNotEmpty() },
        )
    }
}

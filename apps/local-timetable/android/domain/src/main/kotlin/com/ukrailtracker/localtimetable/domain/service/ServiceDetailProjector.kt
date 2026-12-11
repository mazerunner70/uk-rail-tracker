package com.ukrailtracker.localtimetable.domain.service

import com.ukrailtracker.localtimetable.domain.board.StationBoardProjector
import com.ukrailtracker.localtimetable.domain.model.ServiceDetail
import com.ukrailtracker.localtimetable.domain.model.ServiceDetailStop
import com.ukrailtracker.localtimetable.domain.model.StatusLabel

/**
 * Pure projection of MCA/Kafka [ServiceDetail] into commute-facing calling points.
 */
object ServiceDetailProjector {

    data class CallingPointRow(
        val crs: String?,
        val locationName: String,
        val scheduledTimeLabel: String?,
        val expectedLabel: String?,
        val actualTimeLabel: String?,
        val platform: String?,
        val isCancelled: Boolean,
    )

    data class ProjectedService(
        val serviceGuid: String,
        val originCrs: String,
        val destinationCrs: String,
        val scheduledDepartureLabel: String,
        val expectedDepartureLabel: String,
        val scheduledArrivalLabel: String?,
        val expectedArrivalLabel: String?,
        val platform: String?,
        val status: StatusLabel,
        val delayMinutes: Int?,
        val isCancelled: Boolean,
        val operatorName: String,
        val callingPoints: List<CallingPointRow>,
    )

    fun project(
        detail: ServiceDetail,
        destinationNameFallback: String = "",
        stationNameResolver: (String) -> String = { it },
        /** Passenger board CRS (journey origin); defaults to train origin. */
        fromCrs: String? = null,
        /** Passenger alight CRS (journey destination); defaults to train dest. */
        toCrs: String? = null,
    ): ProjectedService {
        val trainOrigin = detail.originCrs.uppercase()
        val trainDest = detail.destCrs.uppercase()
        val from = fromCrs?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: trainOrigin
        val to = toCrs?.trim()?.uppercase()?.takeIf { it.isNotEmpty() } ?: trainDest
        val cancelled =
            detail.statusLabel == StatusLabel.Cancelled ||
                detail.statusLabel == StatusLabel.Deactivated

        // CIF public 0000 = "no advertised time" (pass / non-public). Drop those rows,
        // keep only stops after passenger board (`from`) through alight (`to`), then
        // order by clock with overnight wrap vs the first remaining stop.
        val publicStops = detail.stops.filter { it.scheduledLabel() != null }
        val fromIdx = publicStops.indexOfFirst { it.crs.equals(from, ignoreCase = true) }
        val toIdx = publicStops.indexOfFirst { it.crs.equals(to, ignoreCase = true) }
        val windowStops = when {
            fromIdx >= 0 && toIdx > fromIdx ->
                publicStops.subList(fromIdx + 1, toIdx + 1)
            fromIdx >= 0 ->
                publicStops.subList(fromIdx + 1, publicStops.size)
            else -> publicStops
        }
        val originHhmm = windowStops.firstOrNull()?.scheduledLabel()?.let { hhmmDigits(it) }
        val points = windowStops
            .map { stop ->
                val crs = stop.crs?.uppercase()
                CallingPointRow(
                    crs = crs,
                    locationName = crs?.let(stationNameResolver)
                        ?: destinationNameFallback.ifBlank { crs.orEmpty() },
                    scheduledTimeLabel = stop.scheduledLabel(),
                    expectedLabel = stop.expectedLabel(cancelled),
                    actualTimeLabel = null,
                    platform = stop.effectivePlatform(),
                    isCancelled = cancelled,
                )
            }
            .sortedBy { row ->
                val hhmm = hhmmDigits(row.scheduledTimeLabel) ?: return@sortedBy Int.MAX_VALUE
                comparableMinutes(hhmm, originHhmm ?: hhmm)
            }

        val fromStop = detail.stops.firstOrNull {
            it.crs.equals(from, ignoreCase = true)
        } ?: detail.stops.firstOrNull {
            it.crs.equals(trainOrigin, ignoreCase = true)
        } ?: detail.stops.firstOrNull()
        val toStop = detail.stops.firstOrNull {
            it.crs.equals(to, ignoreCase = true)
        } ?: detail.stops.firstOrNull {
            it.crs.equals(trainDest, ignoreCase = true)
        } ?: detail.stops.lastOrNull()

        val scheduledDep = fromStop?.scheduledDeparturePreferDep()
            ?: detail.scheduledTime
            ?: "—"
        val expectedDep = when {
            cancelled -> "Cancelled"
            else -> fromStop?.expectedDeparturePreferDep()
                ?: if (detail.statusLabel == StatusLabel.Delayed) "Delayed" else "On time"
        }

        return ProjectedService(
            serviceGuid = detail.serviceGuid,
            originCrs = from,
            destinationCrs = to,
            scheduledDepartureLabel = scheduledDep,
            expectedDepartureLabel = expectedDep,
            scheduledArrivalLabel = toStop?.scheduledArrivalPreferArr(),
            expectedArrivalLabel = if (cancelled) {
                "Cancelled"
            } else {
                toStop?.expectedArrivalPreferArr()
            },
            platform = fromStop?.effectivePlatform()
                ?: detail.stops.firstOrNull()?.effectivePlatform(),
            status = detail.statusLabel,
            delayMinutes = detail.delayMinutes,
            isCancelled = cancelled,
            operatorName = StationBoardProjector.OPERATOR_LM,
            callingPoints = points,
        )
    }

    private fun ServiceDetailStop.effectivePlatform(): String? =
        when {
            platformSuppressed -> null
            platform.isNullOrBlank() -> null
            else -> platform.trim()
        }

    private fun ServiceDetailStop.scheduledLabel(): String? =
        firstNonBlank(publicDep, publicArr, forecastDep, forecastArr)

    private fun ServiceDetailStop.expectedLabel(cancelled: Boolean): String? {
        if (cancelled) return "Cancelled"
        return firstNonBlank(forecastDep, forecastArr) ?: "On time"
    }

    private fun ServiceDetailStop.scheduledDeparturePreferDep(): String? =
        firstNonBlank(publicDep, publicArr)

    private fun ServiceDetailStop.expectedDeparturePreferDep(): String? =
        firstNonBlank(forecastDep, publicDep, forecastArr, publicArr)

    private fun ServiceDetailStop.scheduledArrivalPreferArr(): String? =
        firstNonBlank(publicArr, publicDep)

    private fun ServiceDetailStop.expectedArrivalPreferArr(): String? =
        firstNonBlank(forecastArr, publicArr, forecastDep, publicDep)

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() && !isZeroSentinel(it) }?.trim()

    /** CIF advertised-time sentinel: `0000` means no public time, not midnight. */
    private fun isZeroSentinel(label: String?): Boolean =
        hhmmDigits(label) == "0000"

    private fun hhmmDigits(label: String?): String? {
        val digits = label?.filter { it.isDigit() }.orEmpty()
        return digits.takeIf { it.length >= 4 }?.take(4)
    }

    private fun minutesOf(hhmm: String): Int =
        hhmm.take(2).toInt() * 60 + hhmm.substring(2, 4).toInt()

    /** Minutes from operating-day origin; wraps past midnight when stop clock < origin. */
    private fun comparableMinutes(stopHhmm: String, originHhmm: String): Int {
        val stop = minutesOf(stopHhmm)
        val origin = minutesOf(originHhmm)
        return if (stop < origin) stop + 24 * 60 else stop
    }
}

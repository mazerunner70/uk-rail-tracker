package com.ukrailtracker.localtimetable.domain.session.host

import com.ukrailtracker.localtimetable.domain.session.SessionReduceContext
import com.ukrailtracker.localtimetable.domain.session.SessionWalkUpSupport
import com.ukrailtracker.localtimetable.domain.session.toAtSession
import com.ukrailtracker.localtimetable.domain.session.toNearSession
import com.ukrailtracker.localtimetable.domain.usecase.CommuteEffect
import com.ukrailtracker.localtimetable.domain.usecase.CommuteEvent
import com.ukrailtracker.localtimetable.domain.usecase.CommuteSession
import com.ukrailtracker.localtimetable.domain.usecase.CommuteTransition

/**
 * Idle session host. Presence comes from distance events, not the raw GPS fix.
 */
class IdleHost : SessionHost<CommuteSession.Idle> {
    override val typeId: SessionTypeId = SessionTypeId.Idle

    private var liveHandoff: SessionHandoff = SessionHandoff()

    override fun handle(
        session: CommuteSession.Idle,
        event: CommuteEvent,
        context: SessionReduceContext,
    ): CommuteTransition = when (event) {
        is CommuteEvent.NearStation -> CommuteTransition(event.toNearSession())
        is CommuteEvent.AtStation -> CommuteTransition(event.toAtSession())
        is CommuteEvent.SetOriginOverride -> CommuteTransition(
            session = CommuteSession.AtStation(origin = event.origin),
        )
        is CommuteEvent.OsGeofenceEnter -> CommuteTransition(
            session = session,
            effects = listOf(
                CommuteEffect.NotifyProximity(crs = event.crs, stationName = event.stationName),
            ),
        )
        is CommuteEvent.RestorePin -> SessionWalkUpSupport.restorePin(session, event.journey)
        CommuteEvent.ClearOverride,
        CommuteEvent.PermissionLost,
        CommuteEvent.Dismiss -> CommuteTransition(CommuteSession.Idle)
        CommuteEvent.LeftStation,
        is CommuteEvent.Location -> CommuteTransition(session)
        else -> CommuteTransition(session)
    }

    override fun onEntry(
        previousId: SessionTypeId,
        handoff: SessionHandoff,
        session: CommuteSession.Idle,
    ): SessionHandoff {
        liveHandoff = handoff
        return liveHandoff
    }

    override fun onActiveChange(
        previous: CommuteSession.Idle,
        next: CommuteSession.Idle,
        handoff: SessionHandoff,
    ): SessionHandoff {
        liveHandoff = handoff
        return liveHandoff
    }

    override fun onExit(nextId: SessionTypeId): SessionHandoff = liveHandoff
}

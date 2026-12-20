package com.ukrailtracker.localtimetable.ui.station

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.domain.geo.GeoUtils
import com.ukrailtracker.localtimetable.domain.location.LocationProvider
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.repository.BoardRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.session.BoardEffect
import com.ukrailtracker.localtimetable.domain.session.BoardEvent
import com.ukrailtracker.localtimetable.domain.session.BoardPane
import com.ukrailtracker.localtimetable.domain.session.BoardSession
import com.ukrailtracker.localtimetable.domain.session.BoardSessionState
import com.ukrailtracker.localtimetable.domain.session.BoardStep
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingKind
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorder
import java.time.ZonedDateTime
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class StationBoardViewModel(
    private val crsCode: String,
    private val stationRepository: StationRepository,
    private val boardRepository: BoardRepository,
    private val locationProvider: LocationProvider,
    private val timingRecorder: BoardTimingRecorder,
    private val now: () -> ZonedDateTime,
    private val elapsedRealtimeMs: () -> Long = { System.nanoTime() / 1_000_000L },
    private val delayMs: suspend (Long) -> Unit = { delay(it) },
) : ViewModel() {

    private val _uiState = MutableStateFlow<StationBoardUiState>(StationBoardUiState.Loading)
    val uiState: StateFlow<StationBoardUiState> = _uiState.asStateFlow()

    private val _stationInfo = MutableStateFlow<StationInfoState?>(null)
    val stationInfo: StateFlow<StationInfoState?> = _stationInfo.asStateFlow()

    private var session: BoardSessionState? = null
    private var station: Station? = null
    private var stationsByCrs: Map<String, Station> = emptyMap()
    private var distanceMetres: Int? = null
    private var tapStartedAtMs: Long? = null
    private var timingRecorded: Boolean = false
    private var tickJob: Job? = null
    private val inFlight = mutableSetOf<Int>()

    init {
        open()
    }

    fun onEvent(event: BoardEvent) {
        val current = session ?: return
        apply(BoardSession.reduce(current, event))
    }

    private fun open() {
        viewModelScope.launch {
            _uiState.value = StationBoardUiState.Loading
            stationRepository.ensureImported()
            val normalised = crsCode.trim().uppercase()
            val found = stationRepository.getByCrs(normalised)
            if (found == null) {
                _uiState.value = StationBoardUiState.NotFound
                return@launch
            }
            station = found
            stationsByCrs = stationRepository.getAll().associateBy { it.crsCode.trim().uppercase() }
            _stationInfo.value = StationInfoMapper.from(found)
            tapStartedAtMs = elapsedRealtimeMs()
            apply(BoardSession.reduce(BoardSessionState.openDefaults(normalised), BoardEvent.Opened(normalised, now())))
            startDistanceLookup(found)
            startTickJob()
        }
    }

    private fun apply(step: BoardStep) {
        session = step.state
        publish()
        step.effects.forEach { effect ->
            when (effect) {
                is BoardEffect.LoadBoard -> executeLoad(effect)
                is BoardEffect.LoadCallingPoints -> Unit
            }
        }
        maybeRecordTiming()
    }

    private fun executeLoad(effect: BoardEffect.LoadBoard) {
        if (!inFlight.add(effect.requestId)) return
        viewModelScope.launch {
            try {
                val result = boardRepository.board(effect.request)
                val current = session ?: return@launch
                val event = if (effect.requestId == current.otherModeRequestId) {
                    BoardEvent.OtherModeLoaded(effect.requestId, now(), result)
                } else {
                    BoardEvent.BoardLoaded(effect.requestId, now(), result)
                }
                apply(BoardSession.reduce(current, event))
            } finally {
                inFlight.remove(effect.requestId)
            }
        }
    }

    private fun startDistanceLookup(found: Station) {
        viewModelScope.launch {
            val fix = locationProvider.currentLocation(forceRefresh = false) ?: return@launch
            val metres = GeoUtils.haversineMetres(
                fix.latitude,
                fix.longitude,
                found.latitude,
                found.longitude,
            ).roundToInt()
            if (metres <= 0) return@launch
            distanceMetres = metres
            publish()
        }
    }

    private fun startTickJob() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            delayMs(5_000)
            val current = session ?: return@launch
            apply(BoardSession.reduce(current, BoardEvent.Tick(now())))
        }
    }

    private fun publish() {
        val found = station ?: return
        val current = session ?: return
        _uiState.value = toUi(found, current)
    }

    private fun toUi(found: Station, current: BoardSessionState): StationBoardUiState {
        val header = HeaderState(
            name = found.name.trim().ifBlank { found.crsCode },
            crs = found.crsCode.trim().uppercase(),
            distanceMetres = distanceMetres,
            youAreHere = false,
            pinSlot = current.pinSlot,
            freshnessSlot = current.freshnessSlot,
        )
        return when (current.pane) {
            BoardPane.Loading -> StationBoardUiState.Content(
                header = header,
                rows = emptyList(),
                pane = BoardPane.Loading,
                freshnessSlot = current.freshnessSlot,
                stationInfo = null,
            )
            BoardPane.Rows -> StationBoardUiState.Content(
                header = header.copy(freshnessSlot = current.freshnessSlot),
                rows = BoardRowMapper.mapAll(
                    current.projection?.upcomingRows.orEmpty(),
                    stationsByCrs,
                ),
                pane = BoardPane.Rows,
                freshnessSlot = current.freshnessSlot,
                stationInfo = null,
            )
            BoardPane.FirstLoadError -> message(header, MessageKind.FirstLoadError, current)
            BoardPane.NotReady -> message(header, MessageKind.NotReady, current)
            BoardPane.NoData -> message(
                header.copy(freshnessSlot = null),
                MessageKind.NoData,
                current,
                hide = true,
            )
            BoardPane.NoMoreToday -> message(header, MessageKind.NoMoreToday, current)
        }
    }

    private fun message(
        header: HeaderState,
        kind: MessageKind,
        current: BoardSessionState,
        hide: Boolean = false,
    ) = StationBoardUiState.Message(
        header = header,
        kind = kind,
        otherModeHasUpcoming = current.otherModeHasUpcoming,
        hideModeChipsFreshness = hide,
        stripSlot = current.stripSlot,
        mode = current.mode,
    )

    private fun maybeRecordTiming() {
        if (timingRecorded) return
        val current = session ?: return
        if (current.pane == BoardPane.Loading) return
        val started = tapStartedAtMs ?: return
        val elapsed = elapsedRealtimeMs() - started
        timingRecorder.recordTapToFirstBoard(elapsed, BoardTimingKind.Cold, current.crs)
        timingRecorded = true
    }

    companion object {
        fun factory(
            crsCode: String,
            stationRepository: StationRepository,
            boardRepository: BoardRepository,
            locationProvider: LocationProvider,
            timingRecorder: BoardTimingRecorder,
            now: () -> ZonedDateTime,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return StationBoardViewModel(
                    crsCode = crsCode,
                    stationRepository = stationRepository,
                    boardRepository = boardRepository,
                    locationProvider = locationProvider,
                    timingRecorder = timingRecorder,
                    now = now,
                ) as T
            }
        }
    }
}

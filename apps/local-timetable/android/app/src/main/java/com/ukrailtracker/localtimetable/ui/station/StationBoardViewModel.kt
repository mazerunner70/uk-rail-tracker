package com.ukrailtracker.localtimetable.ui.station

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.data.cache.BoardCache
import com.ukrailtracker.localtimetable.data.cache.ChipDismissalStore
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
import com.ukrailtracker.localtimetable.domain.session.DisruptionSeverity
import com.ukrailtracker.localtimetable.domain.session.FreshnessView
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingKind
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorder
import java.time.Duration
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
    private val boardCache: BoardCache? = null,
    private val chipDismissalStore: ChipDismissalStore = ChipDismissalStore(),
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
    private var pollJob: Job? = null
    private var lastRefreshAt: ZonedDateTime? = null
    private var paintedFromCache: Boolean = false
    private var screenVisible: Boolean = false
    private val inFlight = mutableSetOf<Int>()

    init {
        open()
    }

    fun onEvent(event: BoardEvent) {
        val current = session ?: return
        if (event is BoardEvent.ChipDismissed) {
            chipDismissalStore.dismiss(current.crs)
        }
        if (event is BoardEvent.RefreshRequested) {
            lastRefreshAt = event.now
            restartPoll()
        }
        apply(BoardSession.reduce(current, event))
    }

    fun onScreenStarted() {
        screenVisible = true
        val current = session ?: return
        val startedAt = now()
        apply(BoardSession.reduce(current, BoardEvent.ScreenStarted(startedAt)))
        startVisibleJobs()
        val last = lastRefreshAt
        if (last != null && Duration.between(last, startedAt).toMillis() > RETURN_REFRESH_MS) {
            onEvent(BoardEvent.RefreshRequested(startedAt))
        } else {
            restartPoll()
        }
    }

    fun onScreenStopped() {
        screenVisible = false
        tickJob?.cancel()
        pollJob?.cancel()
        tickJob = null
        pollJob = null
        val current = session ?: return
        apply(BoardSession.reduce(current, BoardEvent.ScreenStopped(now())))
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
            apply(
                BoardSession.reduce(
                    BoardSessionState.openDefaults(normalised),
                    BoardEvent.Opened(normalised, now()),
                ),
            )
            startDistanceLookup(found)
            startStillLoadingTick()
            if (screenVisible) {
                onScreenStarted()
            }
        }
    }

    private fun apply(step: BoardStep) {
        session = step.state
        if (step.state.fromCache && step.state.hasGoodBoard) paintedFromCache = true
        publish()
        honourDismissal()
        step.effects.forEach { effect ->
            when (effect) {
                is BoardEffect.LoadBoard -> executeLoad(effect)
                is BoardEffect.LoadCallingPoints -> Unit
                is BoardEffect.ReadCache -> executeReadCache(effect)
                is BoardEffect.WriteCache -> executeWriteCache(effect)
                is BoardEffect.TouchCache -> executeTouchCache(effect)
            }
        }
        maybeRecordTiming()
        maybeStartAgeTicks()
    }

    private fun honourDismissal() {
        val current = session ?: return
        if (!chipDismissalStore.isDismissed(current.crs)) return
        if (!current.chipVisible) return
        apply(BoardSession.reduce(current, BoardEvent.ChipDismissed))
    }

    private fun executeReadCache(effect: BoardEffect.ReadCache) {
        viewModelScope.launch {
            val current = session ?: return@launch
            val cache = boardCache
            if (cache == null) {
                apply(BoardSession.reduce(current, BoardEvent.CacheMiss(now())))
                return@launch
            }
            val cutover = cache.peekCutover(effect.crs) ?: LondonServiceDayClock.DEFAULT_CUTOVER
            val clock = LondonServiceDayClock { now() }
            val serviceDate = clock.serviceDate(cutover)
            val entry = cache.read(effect.crs, serviceDate)
            val latest = session ?: return@launch
            val event = if (entry == null) {
                BoardEvent.CacheMiss(now())
            } else {
                BoardEvent.CacheHit(entry, now())
            }
            apply(BoardSession.reduce(latest, event))
        }
    }

    private fun executeWriteCache(effect: BoardEffect.WriteCache) {
        val cache = boardCache ?: return
        viewModelScope.launch {
            cache.write(effect.crs, effect.serviceDate, effect.answer, effect.fetchedAt)
        }
    }

    private fun executeTouchCache(effect: BoardEffect.TouchCache) {
        val cache = boardCache ?: return
        viewModelScope.launch {
            cache.touch(effect.crs, effect.openedAt)
        }
    }

    private fun executeLoad(effect: BoardEffect.LoadBoard) {
        if (!inFlight.add(effect.requestId)) return
        lastRefreshAt = now()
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

    private fun startStillLoadingTick() {
        if (session?.hasGoodBoard == true) return
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            delayMs(STILL_LOADING_MS)
            val current = session ?: return@launch
            if (current.hasGoodBoard) return@launch
            apply(BoardSession.reduce(current, BoardEvent.Tick(now())))
        }
    }

    private fun maybeStartAgeTicks() {
        val current = session ?: return
        if (!screenVisible || !current.hasGoodBoard) return
        if (tickJob?.isActive == true) return
        startAgeTicks()
    }

    private fun startVisibleJobs() {
        val current = session ?: return
        if (current.hasGoodBoard) {
            startAgeTicks()
        }
        restartPoll()
    }

    private fun startAgeTicks() {
        tickJob?.cancel()
        tickJob = viewModelScope.launch {
            while (screenVisible) {
                delayMs(AGE_TICK_MS)
                if (!screenVisible) return@launch
                val current = session ?: return@launch
                apply(BoardSession.reduce(current, BoardEvent.Tick(now())))
            }
        }
    }

    private fun restartPoll() {
        pollJob?.cancel()
        if (!screenVisible) return
        pollJob = viewModelScope.launch {
            while (screenVisible) {
                delayMs(POLL_MS)
                if (!screenVisible) return@launch
                if (inFlight.isNotEmpty()) continue
                onEvent(BoardEvent.RefreshRequested(now()))
            }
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
        val chip = chipState(found, current)
        return when (current.pane) {
            BoardPane.Loading -> StationBoardUiState.Content(
                header = header,
                rows = emptyList(),
                pane = BoardPane.Loading,
                freshnessSlot = current.freshnessSlot,
                stationInfo = null,
                freshness = current.freshness,
                chip = chip,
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
                freshness = current.freshness,
                chip = chip,
            )
            BoardPane.FirstLoadError -> message(header, MessageKind.FirstLoadError, current, chip = null)
            BoardPane.NotReady -> message(header, MessageKind.NotReady, current, chip = null)
            BoardPane.NoData -> message(
                header.copy(freshnessSlot = null),
                MessageKind.NoData,
                current,
                hide = true,
            )
            BoardPane.NoMoreToday -> message(
                header,
                MessageKind.NoMoreToday,
                current,
                chip = chip,
                freshness = current.freshness,
            )
        }
    }

    private fun chipState(found: Station, current: BoardSessionState): DisruptionChipState? {
        if (!current.chipVisible) return null
        if (chipDismissalStore.isDismissed(current.crs)) return null
        val severity = current.disruption?.severity ?: return null
        if (severity == DisruptionSeverity.Green) return null
        val name = found.name.trim().ifBlank { found.crsCode }
        return DisruptionChipState(
            text = "Disruption affecting $name",
            closeName = DisruptionChipState.CLOSE_NAME,
        )
    }

    private fun message(
        header: HeaderState,
        kind: MessageKind,
        current: BoardSessionState,
        chip: DisruptionChipState? = null,
        hide: Boolean = false,
        freshness: FreshnessView? = null,
    ) = StationBoardUiState.Message(
        header = header,
        kind = kind,
        otherModeHasUpcoming = current.otherModeHasUpcoming,
        hideModeChipsFreshness = hide,
        stripSlot = current.stripSlot,
        mode = current.mode,
        freshness = if (hide) null else freshness,
        chip = if (hide) null else chip,
    )

    private fun maybeRecordTiming() {
        if (timingRecorded) return
        val current = session ?: return
        if (current.pane == BoardPane.Loading) return
        val started = tapStartedAtMs ?: return
        val elapsed = elapsedRealtimeMs() - started
        val kind = if (paintedFromCache) BoardTimingKind.Warm else BoardTimingKind.Cold
        timingRecorder.recordTapToFirstBoard(elapsed, kind, current.crs)
        timingRecorded = true
    }

    companion object {
        const val POLL_MS = 15_000L
        const val AGE_TICK_MS = 1_000L
        const val STILL_LOADING_MS = 5_000L
        const val RETURN_REFRESH_MS = 15_000L

        fun factory(
            crsCode: String,
            stationRepository: StationRepository,
            boardRepository: BoardRepository,
            locationProvider: LocationProvider,
            timingRecorder: BoardTimingRecorder,
            now: () -> ZonedDateTime,
            boardCache: BoardCache? = null,
            chipDismissalStore: ChipDismissalStore = ChipDismissalStore(),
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
                    boardCache = boardCache,
                    chipDismissalStore = chipDismissalStore,
                ) as T
            }
        }
    }
}

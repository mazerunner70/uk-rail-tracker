package com.ukrailtracker.localtimetable.ui.station

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ukrailtracker.localtimetable.data.cache.BoardCache
import com.ukrailtracker.localtimetable.data.cache.ChipDismissalStore
import com.ukrailtracker.localtimetable.data.local.datastore.BoardFavouritesAccess
import com.ukrailtracker.localtimetable.domain.geo.GeoUtils
import com.ukrailtracker.localtimetable.domain.location.LocationProvider
import com.ukrailtracker.localtimetable.domain.model.Station
import com.ukrailtracker.localtimetable.domain.nearby.YouAreHereRule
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
    private val favouritesStore: BoardFavouritesAccess? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow<StationBoardUiState>(StationBoardUiState.Loading)
    val uiState: StateFlow<StationBoardUiState> = _uiState.asStateFlow()

    private val _stationInfo = MutableStateFlow<StationInfoState?>(null)
    val stationInfo: StateFlow<StationInfoState?> = _stationInfo.asStateFlow()

    private val _openCallingAtPicker = MutableStateFlow(false)
    val openCallingAtPicker: StateFlow<Boolean> = _openCallingAtPicker.asStateFlow()

    private val _navigateExploreGuid = MutableStateFlow<String?>(null)
    val navigateExploreGuid: StateFlow<String?> = _navigateExploreGuid.asStateFlow()

    private val _stationCatalogue = MutableStateFlow<Map<String, Station>>(emptyMap())
    val stationCatalogue: StateFlow<Map<String, Station>> = _stationCatalogue.asStateFlow()

    private val _callingAtCrs = MutableStateFlow<String?>(null)
    val callingAtCrs: StateFlow<String?> = _callingAtCrs.asStateFlow()

    private var session: BoardSessionState? = null
    private var station: Station? = null
    private var stationsByCrs: Map<String, Station> = emptyMap()
    private var distanceMetres: Int? = null
    private var youAreHere: Boolean = false
    private var tapStartedAtMs: Long? = null
    private var timingRecorded: Boolean = false
    private var tickJob: Job? = null
    private var pollJob: Job? = null
    private var lastRefreshAt: ZonedDateTime? = null
    private var paintedFromCache: Boolean = false
    private var screenVisible: Boolean = false
    private var pinMessage: String? = null
    private val inFlight = mutableSetOf<Int>()
    private var visitGeneration: Int = 0

    init {
        open()
        collectFavourites()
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

    fun consumeCallingAtPicker() {
        _openCallingAtPicker.value = false
    }

    fun consumeExplore() {
        _navigateExploreGuid.value = null
    }

    fun applyPendingCallingAt(crs: String?) {
        val code = crs?.trim()?.uppercase().orEmpty()
        if (code.isBlank()) return
        onEvent(BoardEvent.CallingAtPicked(code, now()))
    }

    fun resetVisit() {
        visitGeneration += 1
        session = null
        paintedFromCache = false
        timingRecorded = false
        pinMessage = null
        lastRefreshAt = null
        inFlight.clear()
        open()
    }

    fun trackTrain(serviceGuid: String?) {
        val guid = serviceGuid?.trim().orEmpty()
        if (guid.isBlank()) return
        _navigateExploreGuid.value = guid
    }

    private fun collectFavourites() {
        val store = favouritesStore ?: return
        viewModelScope.launch {
            store.orderedFavouritesFlow.collect { ordered ->
                val current = session ?: return@collect
                apply(BoardSession.reduce(current, BoardEvent.FavouritesChanged(ordered, now())))
            }
        }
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
            _stationCatalogue.value = stationsByCrs
            _stationInfo.value = StationInfoMapper.from(found)
            tapStartedAtMs = elapsedRealtimeMs()
            val ordered = favouritesStore?.getOrderedFavourites().orEmpty()
            var opened = BoardSession.reduce(
                BoardSessionState.openDefaults(normalised),
                BoardEvent.Opened(normalised, now()),
            )
            if (ordered.isNotEmpty()) {
                opened = BoardSession.reduce(opened.state, BoardEvent.FavouritesChanged(ordered, now()))
                    .let { BoardStep(it.state, opened.effects + it.effects) }
            }
            apply(opened)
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
                is BoardEffect.LoadCallingPoints -> executeCallingPoints(effect)
                is BoardEffect.ReadCache -> executeReadCache(effect)
                is BoardEffect.WriteCache -> executeWriteCache(effect)
                is BoardEffect.TouchCache -> executeTouchCache(effect)
                is BoardEffect.WriteFavourites -> executeWriteFavourites(effect)
                is BoardEffect.NavigateExplore -> _navigateExploreGuid.value = effect.serviceGuid
                BoardEffect.OpenCallingAtPicker -> _openCallingAtPicker.value = true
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
        val generation = visitGeneration
        viewModelScope.launch {
            try {
                val result = boardRepository.board(effect.request)
                if (generation != visitGeneration) return@launch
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

    private fun executeCallingPoints(effect: BoardEffect.LoadCallingPoints) {
        viewModelScope.launch {
            val result = boardRepository.callingPoints(effect.guid, effect.runDate)
            val current = session ?: return@launch
            apply(
                BoardSession.reduce(
                    current,
                    BoardEvent.CallingPointsLoaded(effect.guid, effect.runDate, result),
                ),
            )
        }
    }

    private fun executeWriteFavourites(effect: BoardEffect.WriteFavourites) {
        val store = favouritesStore
        viewModelScope.launch {
            val pinned = if (store != null) {
                store.toggle(effect.crs)
            } else {
                effect.pin
            }
            val name = station?.name?.trim()?.ifBlank { effect.crs } ?: effect.crs
            pinMessage = PinStarCopy.message(name, pinned)
            val ordered = store?.getOrderedFavourites().orEmpty()
            val current = session ?: return@launch
            apply(BoardSession.reduce(current, BoardEvent.FavouritesChanged(
                ordered.ifEmpty {
                    if (pinned) listOf(effect.crs) else emptyList()
                },
                now(),
            )))
            publish()
        }
    }

    private fun startDistanceLookup(found: Station) {
        viewModelScope.launch {
            val fix = locationProvider.currentLocation(forceRefresh = false) ?: return@launch
            val opened = found.crsCode.trim().uppercase()
            val ranked = stationRepository.getNearby(
                lat = fix.latitude,
                lng = fix.longitude,
                limit = NEARBY_RANK_LIMIT,
            )
            val match = ranked.firstOrNull {
                it.station.crsCode.trim().uppercase() == opened
            }
            val distance = match?.distanceMetres ?: GeoUtils.haversineMetres(
                fix.latitude,
                fix.longitude,
                found.latitude,
                found.longitude,
            )
            val metres = distance.roundToInt()
            distanceMetres = if (metres <= 0) null else metres
            val isClosest = ranked.firstOrNull()
                ?.station?.crsCode?.trim()?.uppercase() == opened
            youAreHere = YouAreHereRule.matches(
                isClosest = isClosest,
                distanceMetres = distance,
                accuracyMetres = fix.accuracyMetres,
                fixEpochMs = fix.epochMs,
                nowEpochMs = now().toInstant().toEpochMilli(),
            )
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
        _callingAtCrs.value = current.callingAtCrs
        _uiState.value = toUi(found, current)
    }

    private fun toUi(found: Station, current: BoardSessionState): StationBoardUiState {
        val stationName = found.name.trim().ifBlank { found.crsCode }
        val pin = BoardChromeMapper.pin(stationName, current.pinned, pinMessage)
        val header = HeaderState(
            name = stationName,
            crs = found.crsCode.trim().uppercase(),
            distanceMetres = distanceMetres,
            youAreHere = youAreHere,
            pinSlot = current.pinSlot,
            freshnessSlot = current.freshnessSlot,
            pin = pin,
        )
        val chip = chipState(found, current)
        val chips = BoardChromeMapper.chips(current, stationsByCrs)
        val strip = BoardChromeMapper.strip(current, stationsByCrs, current.expansions)
        val callingName = current.callingAtCrs?.let { BoardRowMapper.placeName(it, stationsByCrs) }
        return when (current.pane) {
            BoardPane.Loading -> StationBoardUiState.Content(
                header = header,
                rows = emptyList(),
                pane = BoardPane.Loading,
                freshnessSlot = current.freshnessSlot,
                stationInfo = null,
                freshness = current.freshness,
                chip = chip,
                mode = current.mode,
                chips = chips,
                strip = strip,
                pin = pin,
                favouriteNote = current.favouriteNote,
                ceilingNote = current.ceilingNote,
                expansions = current.expansions,
            )
            BoardPane.Rows -> StationBoardUiState.Content(
                header = header.copy(freshnessSlot = current.freshnessSlot),
                rows = BoardRowMapper.mapAll(
                    current.projection?.upcomingRows.orEmpty(),
                    stationsByCrs,
                    current.expansions,
                ),
                pane = BoardPane.Rows,
                freshnessSlot = current.freshnessSlot,
                stationInfo = null,
                freshness = current.freshness,
                chip = chip,
                mode = current.mode,
                chips = chips,
                strip = strip,
                pin = pin,
                showMore = BoardChromeMapper.showMore(current),
                expansions = current.expansions,
                favouriteNote = current.favouriteNote,
                ceilingNote = current.ceilingNote,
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
            BoardPane.FilterEmpty -> message(
                header,
                BoardChromeMapper.filterEmptyKind(current.filterKind),
                current,
                chip = chip,
                freshness = current.freshness,
                callingAtName = callingName,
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
        callingAtName: String? = null,
    ) = StationBoardUiState.Message(
        header = header,
        kind = kind,
        otherModeHasUpcoming = current.otherModeHasUpcoming,
        hideModeChipsFreshness = hide,
        stripSlot = current.stripSlot,
        mode = current.mode,
        freshness = if (hide) null else freshness,
        chip = if (hide) null else chip,
        chips = if (hide) emptyList() else BoardChromeMapper.chips(current, stationsByCrs),
        strip = if (hide) null else BoardChromeMapper.strip(current, stationsByCrs, current.expansions),
        pin = header.pin,
        filterKind = current.filterKind,
        callingAtName = callingAtName,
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
        const val NEARBY_RANK_LIMIT = 500

        fun factory(
            crsCode: String,
            stationRepository: StationRepository,
            boardRepository: BoardRepository,
            locationProvider: LocationProvider,
            timingRecorder: BoardTimingRecorder,
            now: () -> ZonedDateTime,
            boardCache: BoardCache? = null,
            chipDismissalStore: ChipDismissalStore = ChipDismissalStore(),
            favouritesStore: BoardFavouritesAccess? = null,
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
                    favouritesStore = favouritesStore,
                ) as T
            }
        }
    }
}

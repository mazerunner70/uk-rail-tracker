package com.ukrailtracker.localtimetable

import android.app.Application
import android.util.Log
import androidx.room.Room
import com.ukrailtracker.localtimetable.auth.CognitoAuthManager
import com.ukrailtracker.localtimetable.config.AppConfig
import com.ukrailtracker.localtimetable.data.cache.BoardCache
import com.ukrailtracker.localtimetable.data.cache.ChipDismissalStore
import com.ukrailtracker.localtimetable.data.local.datastore.AppPreferencesStore
import com.ukrailtracker.localtimetable.data.local.datastore.CommuteWindowStore
import com.ukrailtracker.localtimetable.data.local.datastore.FavouriteJourneysStore
import com.ukrailtracker.localtimetable.data.local.datastore.FavouritesStore
import com.ukrailtracker.localtimetable.data.local.datastore.PinnedJourneyStore
import com.ukrailtracker.localtimetable.data.local.datastore.RecentJourneysStore
import com.ukrailtracker.localtimetable.data.local.datastore.RecentSearchStore
import com.ukrailtracker.localtimetable.data.local.datastore.StationMetaStore
import com.ukrailtracker.localtimetable.data.local.db.AppDatabase
import com.ukrailtracker.localtimetable.data.local.parse.StationsJsonParser
import com.ukrailtracker.localtimetable.data.local.source.AssetStationsDataSource
import com.ukrailtracker.localtimetable.data.local.store.StationStore
import com.ukrailtracker.localtimetable.data.remote.LocalTimetableApiClient
import com.ukrailtracker.localtimetable.data.repository.BoardRepositoryImpl
import com.ukrailtracker.localtimetable.data.repository.DepartureRepositoryImpl
import com.ukrailtracker.localtimetable.data.repository.JourneyLogRepository
import com.ukrailtracker.localtimetable.data.repository.JourneyRepositoryImpl
import com.ukrailtracker.localtimetable.data.repository.NetworkExploreRepository
import com.ukrailtracker.localtimetable.data.repository.StationRepositoryImpl
import com.ukrailtracker.localtimetable.data.repository.TimetableLoadGate
import com.ukrailtracker.localtimetable.domain.commute.CommuteSessionController
import com.ukrailtracker.localtimetable.domain.location.LocationProvider
import com.ukrailtracker.localtimetable.domain.repository.BoardRepository
import com.ukrailtracker.localtimetable.domain.repository.DepartureRepository
import com.ukrailtracker.localtimetable.domain.repository.JourneyRepository
import com.ukrailtracker.localtimetable.domain.repository.StationRepository
import com.ukrailtracker.localtimetable.domain.time.LondonServiceDayClock
import com.ukrailtracker.localtimetable.domain.time.ServiceDayClock
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingRecorder
import com.ukrailtracker.localtimetable.domain.timing.BoardTimingSink
import com.ukrailtracker.localtimetable.domain.usecase.GetNearbyStationsUseCase
import com.ukrailtracker.localtimetable.location.FusedLocationProvider
import com.ukrailtracker.localtimetable.location.geofence.StationGeofenceController
import com.ukrailtracker.localtimetable.worker.GeofenceRearmScheduler
import com.ukrailtracker.localtimetable.worker.HomeRefreshScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class AppContainer(
    app: Application,
    val config: AppConfig = AppConfig.fromBuildConfig(),
) {
    private val appContext = app.applicationContext
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: AppDatabase = Room.databaseBuilder(
        appContext,
        AppDatabase::class.java,
        "local_timetable.db",
    ).fallbackToDestructiveMigration().build()

    val cognitoAuth = CognitoAuthManager(appContext, config)

    val apiClient: LocalTimetableApiClient = LocalTimetableApiClient(
        baseUrl = config.apiBaseUrl,
        getAccessToken = if (config.authEnabled) {
            { cognitoAuth.getBearerToken() }
        } else {
            null
        },
    )

    val loadGate = TimetableLoadGate(apiClient)

    val networkExploreRepository = NetworkExploreRepository(
        api = apiClient,
        loadGate = loadGate,
    )

    val stationRepository: StationRepository = StationRepositoryImpl(
        stationsSource = AssetStationsDataSource(appContext),
        parser = StationsJsonParser(),
        store = StationStore(database.stationDao()),
        metaStore = StationMetaStore(appContext),
    )

    val locationProvider: LocationProvider = FusedLocationProvider(app)

    val latestSpeedMps = MutableStateFlow<Double?>(null)

    val getNearbyStations: GetNearbyStationsUseCase = GetNearbyStationsUseCase(
        locationProvider = locationProvider,
        stationRepository = stationRepository,
    )

    val departureRepository: DepartureRepository = DepartureRepositoryImpl(
        api = apiClient,
        stationRepository = stationRepository,
        loadGate = loadGate,
    )

    val serviceDayClock: ServiceDayClock = LondonServiceDayClock()

    val boardTimingRecorder: BoardTimingRecorder = BoardTimingRecorder(
        enabled = BuildConfig.DEBUG,
        sink = BoardTimingSink { line -> Log.d("BoardTiming", line) },
    )

    val boardRepository: BoardRepository = BoardRepositoryImpl(
        api = apiClient,
        loadGate = loadGate,
    )

    val boardCache: BoardCache = BoardCache(
        java.io.File(appContext.filesDir, BoardCache.DIRECTORY_NAME),
    )

    val chipDismissalStore: ChipDismissalStore = ChipDismissalStore()

    val journeyRepository: JourneyRepository = JourneyRepositoryImpl(
        api = apiClient,
        stationRepository = stationRepository,
        loadGate = loadGate,
    )

    val journeyLogRepository = JourneyLogRepository(database.journeyLogDao())

    val recentSearchStore = RecentSearchStore(app)
    val favouritesStore = FavouritesStore(app)
    val favouriteJourneysStore = FavouriteJourneysStore(app)
    val recentJourneysStore = RecentJourneysStore(app)
    val pinnedJourneyStore = PinnedJourneyStore(app)
    val commuteWindowStore = CommuteWindowStore(app)
    val appPreferencesStore = AppPreferencesStore(app)
    val homeRefreshScheduler = HomeRefreshScheduler(app)
    val geofenceRearmScheduler = GeofenceRearmScheduler(app)
    val stationGeofenceController = StationGeofenceController(
        appContext = app,
        locationProvider = locationProvider,
        stationRepository = stationRepository,
        favouritesStore = favouritesStore,
        commuteWindowStore = commuteWindowStore,
    )

    val commuteSessionController = CommuteSessionController(
        appContext = app,
        scope = ioScope,
        stationRepository = stationRepository,
        journeyRepository = journeyRepository,
        locationProvider = locationProvider,
        favouritesStore = favouritesStore,
        pinnedJourneyStore = pinnedJourneyStore,
        journeyLogRepository = journeyLogRepository,
        onLatestSpeedMps = { latestSpeedMps.value = it },
    )

    fun armStationGeofencesAsync(forceLocationRefresh: Boolean = true) {
        geofenceRearmScheduler.scheduleNow()
        ioScope.launch {
            stationGeofenceController.armFromCurrentLocation(forceLocationRefresh)
        }
    }
}

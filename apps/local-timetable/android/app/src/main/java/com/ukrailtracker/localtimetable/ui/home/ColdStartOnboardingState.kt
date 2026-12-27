package com.ukrailtracker.localtimetable.ui.home

/** Cold-start onboarding and inline GPS-recovery UI state for Home (SCRUM-97, KDD-010). */
data class HomeOnboardingBannerState(
    val showColdStartCard: Boolean,
    val showEnableGpsCta: Boolean,
    val showSetHomeWorkAction: Boolean,
    val showNearbyStationsAction: Boolean,
) {
    companion object {
        fun derive(
            hasCards: Boolean,
            gpsAvailable: Boolean,
        ): HomeOnboardingBannerState {
            val coldStart = !hasCards
            return HomeOnboardingBannerState(
                showColdStartCard = coldStart,
                showEnableGpsCta = !gpsAvailable,
                showSetHomeWorkAction = coldStart,
                showNearbyStationsAction = coldStart,
            )
        }
    }
}

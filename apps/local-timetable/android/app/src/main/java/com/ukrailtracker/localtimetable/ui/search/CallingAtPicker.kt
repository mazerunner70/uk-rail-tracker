package com.ukrailtracker.localtimetable.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ukrailtracker.localtimetable.ui.station.CallingAtPickerCopy

@Composable
fun CallingAtPickerRoute(
    fromCrs: String,
    onBack: () -> Unit,
    onPicked: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    SearchRoute(
        onBack = onBack,
        onStationClick = { crs ->
            if (CallingAtPickerCopy.refuses(fromCrs, crs)) return@SearchRoute
            onPicked(crs)
        },
        modifier = modifier,
    )
}

package com.akilimo.mobile.ui.screens.onboarding.steps

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.akilimo.mobile.ui.components.compose.StatusTone
import com.akilimo.mobile.ui.components.compose.StatusChip
import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.MyLocation
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.Icons
import com.akilimo.mobile.ui.components.compose.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import com.akilimo.mobile.ui.components.compose.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.akilimo.mobile.R
import com.akilimo.mobile.enums.EnumCountry
import com.akilimo.mobile.enums.EnumCoverageStatus
import com.akilimo.mobile.navigation.LocationPickerRoute
import com.akilimo.mobile.network.LocationProblem
import com.akilimo.mobile.ui.components.compose.rememberLocationPermissionRequest
import com.akilimo.mobile.ui.viewmodels.OnboardingViewModel

@StringRes
private fun LocationProblem.messageRes(): Int = when (this) {
    LocationProblem.DISABLED -> R.string.lbl_location_disabled
    LocationProblem.PERMISSION_DENIED -> R.string.lbl_location_permission_denied
    LocationProblem.FAILED -> R.string.lbl_location_error
}

@Composable
fun LocationStep(
    latitude: Double,
    longitude: Double,
    altitude: Double,
    zoomLevel: Double,
    country: EnumCountry,
    coverage: EnumCoverageStatus,
    isLocating: Boolean,
    problem: LocationProblem?,
    error: String?,
    onEvent: (OnboardingViewModel.Event) -> Unit,
    navController: NavHostController,
    modifier: Modifier = Modifier,
) {
    val hasLocation = latitude != 0.0 || longitude != 0.0

    val requestLocation = rememberLocationPermissionRequest(
        onGranted = { onEvent(OnboardingViewModel.Event.LocateRequested) },
        onDenied = { onEvent(OnboardingViewModel.Event.LocationPermissionDenied) },
    )

    Column(
        modifier = modifier
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.lbl_farm_location), style = MaterialTheme.typography.headlineSmall)
        Text(
            text = stringResource(R.string.msg_location_reason),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // Coverage in words plus colour; the outside case keeps its advice to move the pin
        when (coverage) {
            EnumCoverageStatus.INSIDE -> StatusChip(
                text = stringResource(R.string.lbl_location_inside),
                tone = StatusTone.Success,
                icon = Icons.Outlined.Check,
            )
            EnumCoverageStatus.OUTSIDE -> StatusChip(
                text = stringResource(R.string.lbl_location_outside),
                tone = StatusTone.Error,
                icon = Icons.Outlined.WarningAmber,
            )
            else -> Unit
        }
        if (hasLocation) {
            Text(
                stringResource(R.string.lbl_lat_lng_format, latitude, longitude),
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (error != null) {
            Text(error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        } else if (coverage == EnumCoverageStatus.OUTSIDE) {
            Text(
                stringResource(R.string.lbl_coverage_outside),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        problem?.let {
            Text(
                stringResource(it.messageRes()),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }

        Button(
            onClick = requestLocation,
            enabled = !isLocating,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (isLocating) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.lbl_locating))
            } else {
                Icon(Icons.Outlined.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.lbl_current_location))
            }
        }

        OutlinedButton(
            onClick = {
                navController.navigate(
                    LocationPickerRoute(
                        lat = latitude,
                        lon = longitude,
                        zoom = zoomLevel,
                        countryCode = country.takeIf { it != EnumCountry.Unsupported }?.name.orEmpty(),
                    )
                )
            },
            enabled = !isLocating,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.Place, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.lbl_manual_location))
        }
    }
}

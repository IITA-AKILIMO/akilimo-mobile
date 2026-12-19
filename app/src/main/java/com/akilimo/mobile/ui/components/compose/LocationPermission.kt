package com.akilimo.mobile.ui.components.compose

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.akilimo.mobile.network.LocationHelper

/**
 * Returns a function that makes sure location access is allowed: [onGranted] runs at once when it
 * already is, otherwise the system prompt is shown and [onGranted] or [onDenied] follows its answer.
 * Coarse (approximate) location is enough to place a farm.
 */
@Composable
fun rememberLocationPermissionRequest(
    onGranted: () -> Unit,
    onDenied: () -> Unit,
): () -> Unit {
    val context = LocalContext.current
    val currentOnGranted by rememberUpdatedState(onGranted)
    val currentOnDenied by rememberUpdatedState(onDenied)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) currentOnGranted() else currentOnDenied()
    }
    return {
        if (LocationHelper.hasPermission(context)) {
            currentOnGranted()
        } else {
            launcher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }
}

package com.akilimo.mobile.ui.screens.onboarding.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.akilimo.mobile.ui.components.compose.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import com.akilimo.mobile.R
import com.akilimo.mobile.ui.components.compose.cardSurface
import com.akilimo.mobile.ui.theme.AkilimoSpacing
import com.akilimo.mobile.ui.viewmodels.OnboardingViewModel

/**
 * The page title is shown by the wizard's page header, so this holds a short summary, a link to the
 * full disclaimer (which opens in a dialog) and the agreement.
 */
@Composable
fun DisclaimerStep(
    disclaimerRead: Boolean,
    error: String?,
    onEvent: (OnboardingViewModel.Event) -> Unit,
    modifier: Modifier = Modifier,
) {
    // rememberSaveable: rotating with the full text open keeps it open
    var showFull by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(AkilimoSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AkilimoSpacing.sm),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .cardSurface()
                .padding(AkilimoSpacing.md),
        ) {
            Text(
                text = stringResource(R.string.important_instructions_short),
                // Read by every farmer: 18sp with generous line height
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 28.sp),
            )
            LegalLink(
                text = stringResource(R.string.lbl_read_full_disclaimer),
                onClick = { showFull = true },
            )
        }
        AgreementCheckRow(
            checked = disclaimerRead,
            label = stringResource(R.string.lbl_agree_to_disclaimer),
            onCheckedChange = { onEvent(OnboardingViewModel.Event.DisclaimerChecked(it)) },
        )
        if (error != null) {
            Text(text = error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
    }

    if (showFull) {
        AlertDialog(
            onDismissRequest = { showFull = false },
            title = { Text(stringResource(R.string.important_instructions_title)) },
            text = {
                Text(
                    text = stringResource(R.string.important_instructions),
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 28.sp),
                )
            },
            confirmButton = {
                TextButton(onClick = { showFull = false }) { Text(stringResource(R.string.cmp_close)) }
            },
        )
    }
}

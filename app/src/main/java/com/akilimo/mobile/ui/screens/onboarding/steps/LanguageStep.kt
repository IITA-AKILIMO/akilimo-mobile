package com.akilimo.mobile.ui.screens.onboarding.steps

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.akilimo.mobile.Locales
import com.akilimo.mobile.ui.components.compose.RadioButtonRow
import com.akilimo.mobile.ui.theme.AkilimoSpacing

/**
 * First page of the first-run wizard: the farmer picks the app language before reading anything else.
 * Each language is written in its own language, so it can be recognised whatever the phone is set to.
 */
@Composable
fun LanguageStep(
    selectedTag: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(AkilimoSpacing.md)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(AkilimoSpacing.xs),
    ) {
        Locales.supportedLocales.forEach { locale ->
            RadioButtonRow(
                label = locale.getDisplayLanguage(locale).replaceFirstChar { it.uppercaseChar() },
                selected = locale.toLanguageTag() == selectedTag,
                onClick = { onSelect(locale.toLanguageTag()) },
            )
        }
    }
}

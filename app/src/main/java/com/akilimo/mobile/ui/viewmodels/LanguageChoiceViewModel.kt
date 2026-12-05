package com.akilimo.mobile.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akilimo.mobile.data.AppSettingsDataStore
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.launch
import javax.inject.Inject

/** The language picked on the first page of the first-run wizard. */
@HiltViewModel
class LanguageChoiceViewModel @Inject constructor(
    private val appSettings: AppSettingsDataStore
) : ViewModel() {

    /**
     * Saves [tag] as the app language (and turns the override on), then calls [onSaved] so the screen can apply it.
     * The settings are written first, as the language rules require.
     */
    fun chooseLanguage(tag: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            appSettings.setLanguageTagAndOverride(tag)
            onSaved()
        }
    }
}

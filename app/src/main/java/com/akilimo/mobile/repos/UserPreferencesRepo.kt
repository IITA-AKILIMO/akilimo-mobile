package com.akilimo.mobile.repos

import com.akilimo.mobile.dao.UserPreferencesDao
import com.akilimo.mobile.entities.UserPreferences
import com.akilimo.mobile.network.reportError

// reportError drops cancellations: leaving a screen cancels in-flight reads and must not reach Sentry
class UserPreferencesRepo(private val dao: UserPreferencesDao) {

    suspend fun getOrDefault(): UserPreferences =
        runCatching { dao.getPreferences() }
            .onFailure { ex -> reportError(ex) }
            .getOrNull() ?: UserPreferences()

    suspend fun save(preferences: UserPreferences) {
        runCatching { dao.insertOrReplace(preferences) }
            .onFailure { ex -> reportError(ex) }
    }
}

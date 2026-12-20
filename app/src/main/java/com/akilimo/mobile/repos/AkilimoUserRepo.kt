package com.akilimo.mobile.repos

import com.akilimo.mobile.dao.AkilimoUserDao
import com.akilimo.mobile.entities.AkilimoUser
import com.akilimo.mobile.network.reportError

class AkilimoUserRepo(private val dao: AkilimoUserDao) {
    suspend fun saveOrUpdateUser(user: AkilimoUser, userName: String) {
        val existing = dao.findOne(userName)
        if (existing != null) {
            dao.update(user)
        } else {
            dao.insert(
                user.copy(
                    userName = userName
                )
            )
        }
    }

    suspend fun getUser(userName: String): AkilimoUser? =
        runCatching { dao.findOne(userName) }
            .onFailure { ex -> reportError(ex) }
            .getOrNull()
}

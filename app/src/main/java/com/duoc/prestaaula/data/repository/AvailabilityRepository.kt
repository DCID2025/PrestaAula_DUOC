package com.duoc.prestaaula.data.repository

import com.duoc.prestaaula.data.remote.AvailabilityInput
import com.duoc.prestaaula.data.remote.UsersApi
import com.duoc.prestaaula.data.remote.authenticated
import com.duoc.prestaaula.data.session.SessionManager

class AvailabilityRepository(private val api: UsersApi, private val session: SessionManager) {
    suspend fun list() = authenticated(session) { api.availability(it) }

    suspend fun add(day: Int, startBlock: Int, endBlock: Int) =
        authenticated(session) { api.addAvailability(it, AvailabilityInput(day, startBlock, endBlock)) }

    suspend fun remove(id: Long) = authenticated(session) { api.removeAvailability(it, id) }
}

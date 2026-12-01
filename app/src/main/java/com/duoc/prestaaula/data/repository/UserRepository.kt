package com.duoc.prestaaula.data.repository

import com.duoc.prestaaula.data.remote.Credentials
import com.duoc.prestaaula.data.remote.Registration
import com.duoc.prestaaula.data.remote.UsersApi
import com.duoc.prestaaula.data.remote.request

class UserRepository(private val api: UsersApi) {
    suspend fun login(email: String, password: String) =
        request { api.login(Credentials(email.trim().lowercase(), password)) }

    suspend fun registerTeacher(name: String, email: String, password: String) =
        request { api.register(Registration(name.trim(), email.trim().lowercase(), password)) }

    suspend fun logout(token: String) = request { api.logout("Bearer $token") }
}

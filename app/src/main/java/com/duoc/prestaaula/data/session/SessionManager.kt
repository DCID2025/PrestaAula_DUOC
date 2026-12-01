package com.duoc.prestaaula.data.session

import android.content.Context
import com.duoc.prestaaula.data.remote.AuthSession
import com.google.gson.Gson
import com.google.gson.JsonParseException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

interface SessionStorage {
    fun read(): AuthSession?
    fun write(session: AuthSession?)
}

class SessionManager(private val storage: SessionStorage) {
    private val _current = MutableStateFlow(storage.read())
    val current = _current.asStateFlow()

    @Synchronized
    fun login(session: AuthSession) {
        storage.write(session)
        _current.value = session
    }

    @Synchronized
    fun logout(expectedToken: String? = null): AuthSession? {
        val active = _current.value ?: return null
        if (expectedToken != null && active.token != expectedToken) return null
        storage.write(null)
        _current.value = null
        return active
    }
}

class PreferencesSessionStorage(context: Context, private val gson: Gson) : SessionStorage {
    private val prefs = context.getSharedPreferences("session", Context.MODE_PRIVATE)

    override fun read(): AuthSession? = try {
        prefs.getString("remote_session", null)?.let { gson.fromJson(it, AuthSession::class.java) }
    } catch (_: JsonParseException) {
        null
    }

    override fun write(session: AuthSession?) {
        prefs.edit().putString("remote_session", session?.let { gson.toJson(it) }).apply()
    }
}

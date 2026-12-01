package com.duoc.prestaaula.data.repository

import com.duoc.prestaaula.data.local.SnapshotCache
import com.duoc.prestaaula.data.remote.AuthSession
import com.duoc.prestaaula.data.remote.ResourcesApi
import com.duoc.prestaaula.data.remote.ResourcesSnapshot
import com.duoc.prestaaula.data.remote.authenticated
import com.duoc.prestaaula.data.session.SessionManager
import com.duoc.prestaaula.domain.model.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ResourcesSync(val snapshot: ResourcesSnapshot? = null, val error: String? = null)

class ResourcesRepository(
    private val api: ResourcesApi,
    private val session: SessionManager,
    private val cache: SnapshotCache
) {
    private data class OwnedSync(val token: String, val state: ResourcesSync)

    private val latest = MutableStateFlow<OwnedSync?>(null)
    private val mutex = Mutex()
    val sync = combine(latest, session.current) { saved, current ->
        if (saved != null && saved.token == current?.token) saved.state else ResourcesSync()
    }.distinctUntilChanged()
    val snapshots = sync.mapNotNull { it.snapshot }.distinctUntilChanged()

    suspend fun refresh() {
        val credentials = session.current.value ?: return
        mutex.withLock { refreshLocked(credentials) }
    }

    internal suspend fun <T> read(call: suspend ResourcesApi.(String) -> T): Outcome<T> =
        authenticated(session) { api.call(it) }

    internal suspend fun <T> change(call: suspend ResourcesApi.(String) -> T): Outcome<T> {
        val credentials = session.current.value
        return mutex.withLock {
            val result = authenticated(session, credentials) { api.call(it) }
            if (result is Outcome.Success && credentials != null) refreshLocked(credentials)
            result
        }
    }

    private suspend fun refreshLocked(credentials: AuthSession) {
        if (session.current.value?.token != credentials.token) return
        val previous = latest.value?.takeIf { it.token == credentials.token }
        val snapshot = if (previous == null) cache.read(credentials.user) else previous.state.snapshot
        if (previous == null && snapshot != null && session.current.value?.token == credentials.token) {
            latest.value = OwnedSync(credentials.token, ResourcesSync(snapshot))
        }
        val result = authenticated(session, credentials) { api.overview(it) }
        if (session.current.value?.token != credentials.token) return
        latest.value = OwnedSync(credentials.token, when (result) {
            is Outcome.Success -> ResourcesSync(result.value)
            is Outcome.Failure -> ResourcesSync(snapshot, result.message)
        })
        if (result is Outcome.Success) cache.write(credentials.user, result.value)
    }
}

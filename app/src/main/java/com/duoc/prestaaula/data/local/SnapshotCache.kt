package com.duoc.prestaaula.data.local

import android.database.SQLException
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.duoc.prestaaula.data.remote.ResourcesSnapshot
import com.duoc.prestaaula.domain.model.UserProfile
import com.google.gson.Gson
import com.google.gson.JsonParseException

@Entity(tableName = "resource_snapshots")
data class CachedSnapshot(@PrimaryKey val cacheKey: String, val payload: String)

@Dao
interface SnapshotDao {
    @Query("SELECT payload FROM resource_snapshots WHERE cacheKey = :key")
    suspend fun read(key: String): String?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun write(data: CachedSnapshot)
}

interface SnapshotCache {
    suspend fun read(user: UserProfile): ResourcesSnapshot?
    suspend fun write(user: UserProfile, snapshot: ResourcesSnapshot)
}

class RoomSnapshotCache(
    private val dao: SnapshotDao,
    private val gson: Gson,
    private val server: String
) : SnapshotCache {
    override suspend fun read(user: UserProfile): ResourcesSnapshot? = try {
        dao.read(key(user))?.let { gson.fromJson(it, ResourcesSnapshot::class.java) }
    } catch (_: SQLException) {
        null
    } catch (_: JsonParseException) {
        null
    }

    override suspend fun write(user: UserProfile, snapshot: ResourcesSnapshot) {
        try {
            dao.write(CachedSnapshot(key(user), gson.toJson(snapshot)))
        } catch (_: SQLException) {
            // Los datos del servidor se muestran aunque no se pueda renovar la copia local.
        }
    }

    private fun key(user: UserProfile) = "$server|${user.id}|${user.email}|${user.role}"
}

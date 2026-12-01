package com.duoc.prestaaula.di

import android.content.Context
import com.duoc.prestaaula.BuildConfig
import com.duoc.prestaaula.data.local.PrestaAulaDatabase
import com.duoc.prestaaula.data.local.RoomSnapshotCache
import com.duoc.prestaaula.data.remote.HolidaysApi
import com.duoc.prestaaula.data.remote.ResourcesApi
import com.duoc.prestaaula.data.remote.UsersApi
import com.duoc.prestaaula.data.repository.AvailabilityRepository
import com.duoc.prestaaula.data.repository.EquipmentRepository
import com.duoc.prestaaula.data.repository.HolidayRepository
import com.duoc.prestaaula.data.repository.LoanRepository
import com.duoc.prestaaula.data.repository.ResourcesRepository
import com.duoc.prestaaula.data.repository.UserRepository
import com.duoc.prestaaula.data.session.PreferencesSessionStorage
import com.duoc.prestaaula.data.session.SessionManager
import com.google.gson.Gson
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

/** Contenedor de dependencias manual (sin librerías de inyección). */
class AppContainer(context: Context) {
    private val appContext = context.applicationContext
    private val database = PrestaAulaDatabase.getInstance(appContext)
    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
    private val usersApi = retrofit(BuildConfig.USUARIOS_URL).create(UsersApi::class.java)

    val sessionManager = SessionManager(PreferencesSessionStorage(appContext, gson))
    val userRepository = UserRepository(usersApi)
    val resourcesRepository = ResourcesRepository(
        retrofit(BuildConfig.RECURSOS_URL).create(ResourcesApi::class.java),
        sessionManager,
        RoomSnapshotCache(database.snapshotDao(), gson, BuildConfig.RECURSOS_URL)
    )
    val equipmentRepository = EquipmentRepository(resourcesRepository)
    val loanRepository = LoanRepository(resourcesRepository)
    val availabilityRepository = AvailabilityRepository(usersApi, sessionManager)
    val holidayRepository = HolidayRepository(retrofit("https://date.nager.at/").create(HolidaysApi::class.java))

    private fun retrofit(url: String): Retrofit = Retrofit.Builder()
        .baseUrl(url)
        .client(client)
        .addConverterFactory(GsonConverterFactory.create(gson))
        .build()
}

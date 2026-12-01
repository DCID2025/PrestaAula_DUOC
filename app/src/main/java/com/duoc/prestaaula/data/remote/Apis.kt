package com.duoc.prestaaula.data.remote

import com.duoc.prestaaula.data.local.entity.AvailabilityEntity
import com.duoc.prestaaula.data.local.entity.EquipmentEntity
import com.duoc.prestaaula.data.local.entity.EquipmentStatus
import com.duoc.prestaaula.data.local.entity.LoanDetail
import com.duoc.prestaaula.domain.model.UserProfile
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

data class Credentials(val email: String, val password: String)
data class Registration(val name: String, val email: String, val password: String)
data class AuthSession(val token: String, val user: UserProfile)
data class AvailabilityInput(val dayOfWeek: Int, val startBlock: Int, val endBlock: Int)

interface UsersApi {
    @POST("api/auth/login")
    suspend fun login(@Body credentials: Credentials): AuthSession

    @POST("api/auth/register")
    suspend fun register(@Body input: Registration): AuthSession

    @DELETE("api/auth/logout")
    suspend fun logout(@Header("Authorization") auth: String)

    @GET("api/availability")
    suspend fun availability(@Header("Authorization") auth: String): List<AvailabilityEntity>

    @POST("api/availability")
    suspend fun addAvailability(
        @Header("Authorization") auth: String,
        @Body input: AvailabilityInput
    ): AvailabilityEntity

    @DELETE("api/availability/{id}")
    suspend fun removeAvailability(@Header("Authorization") auth: String, @Path("id") id: Long)
}

data class EquipmentInput(
    val type: String,
    val brand: String,
    val internalCode: String,
    val status: EquipmentStatus,
    val notes: String
)
data class ReservationInput(val equipmentId: Long, val course: String, val dateEpochDay: Long, val block: Int)
data class SavedId(val id: Long)
data class SlotResult(val message: String?)
data class ReturnResult(val incident: Boolean)
data class OccupiedSlot(val equipmentId: Long, val dateEpochDay: Long, val block: Int)
data class ResourcesSnapshot(
    val equipment: List<EquipmentEntity>,
    val loans: List<LoanDetail>,
    val occupiedSlots: List<OccupiedSlot>
)

interface ResourcesApi {
    @GET("api/overview")
    suspend fun overview(@Header("Authorization") auth: String): ResourcesSnapshot

    @POST("api/equipment")
    suspend fun createEquipment(@Header("Authorization") auth: String, @Body input: EquipmentInput): SavedId

    @PUT("api/equipment/{id}")
    suspend fun updateEquipment(
        @Header("Authorization") auth: String,
        @Path("id") id: Long,
        @Body input: EquipmentInput
    ): SavedId

    @DELETE("api/equipment/{id}")
    suspend fun deleteEquipment(@Header("Authorization") auth: String, @Path("id") id: Long)

    @GET("api/loans/slot")
    suspend fun checkSlot(
        @Header("Authorization") auth: String,
        @Query("equipmentId") equipmentId: Long,
        @Query("date") date: Long,
        @Query("block") block: Int
    ): SlotResult

    @POST("api/loans")
    suspend fun reserve(@Header("Authorization") auth: String, @Body input: ReservationInput): SavedId

    @PATCH("api/loans/{id}/pickup")
    suspend fun pickup(@Header("Authorization") auth: String, @Path("id") id: Long)

    @Multipart
    @POST("api/loans/{id}/return")
    suspend fun returnLoan(
        @Header("Authorization") auth: String,
        @Path("id") id: Long,
        @Part("condition") condition: RequestBody,
        @Part("observations") observations: RequestBody,
        @Part photo: MultipartBody.Part?
    ): ReturnResult

    @DELETE("api/loans/{id}")
    suspend fun cancel(@Header("Authorization") auth: String, @Path("id") id: Long)
}

data class PublicHoliday(val date: String, val localName: String, val global: Boolean, val types: List<String>)

interface HolidaysApi {
    @GET("api/v3/PublicHolidays/{year}/CL")
    suspend fun holidays(@Path("year") year: Int): List<PublicHoliday>
}

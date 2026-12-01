package com.duoc.prestaaula.data.repository

import com.duoc.prestaaula.data.local.entity.ReturnCondition
import com.duoc.prestaaula.data.remote.ReservationInput
import com.duoc.prestaaula.domain.model.Outcome
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class LoanRepository(private val resources: ResourcesRepository) {
    fun observeAllDetails() = resources.snapshots.map { it.loans }
    fun observeDetail(id: Long) = observeAllDetails().map { list -> list.find { it.loan.id == id } }

    suspend fun checkSlot(equipmentId: Long, date: Long, block: Int) =
        resources.read { checkSlot(it, equipmentId, date, block).message }

    suspend fun reserve(equipmentId: Long, course: String, date: Long, block: Int) =
        resources.change { reserve(it, ReservationInput(equipmentId, course.trim(), date, block)).id }

    suspend fun pickup(loanId: Long) = resources.change { pickup(it, loanId) }
    suspend fun cancel(loanId: Long) = resources.change { cancel(it, loanId) }

    suspend fun returnLoan(loanId: Long, condition: ReturnCondition, observations: String, photoPath: String?): Outcome<Boolean> {
        val photo = photoPath?.let { path ->
            withContext(Dispatchers.IO) {
                val file = File(path)
                if (!file.isFile || file.length() == 0L) {
                    return@withContext Outcome.Failure("La fotografía no está disponible. Vuelve a capturarla")
                }
                if (file.length() > 10 * 1024 * 1024) {
                    return@withContext Outcome.Failure("La fotografía supera los 10 MB")
                }
                Outcome.Success(
                    MultipartBody.Part.createFormData("photo", "devolucion.jpg", file.asRequestBody(JPEG))
                )
            }
        }
        if (photo is Outcome.Failure) return photo
        val photoPart = (photo as? Outcome.Success)?.value
        return resources.change {
            returnLoan(it, loanId, condition.name.toRequestBody(TEXT), observations.trim().toRequestBody(TEXT), photoPart).incident
        }
    }

    private companion object {
        val JPEG = "image/jpeg".toMediaType()
        val TEXT = "text/plain; charset=utf-8".toMediaType()
    }
}

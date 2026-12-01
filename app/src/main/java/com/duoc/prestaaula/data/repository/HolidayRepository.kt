package com.duoc.prestaaula.data.repository

import com.duoc.prestaaula.data.remote.HolidaysApi
import com.duoc.prestaaula.data.remote.request
import com.duoc.prestaaula.domain.model.Outcome
import java.time.LocalDate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class HolidayRepository(private val api: HolidaysApi) {
    private val holidaysByYear = mutableMapOf<Int, Map<String, String>>()
    private val mutex = Mutex()

    suspend fun holidayName(epochDay: Long): Outcome<String?> = mutex.withLock {
        val date = LocalDate.ofEpochDay(epochDay)
        val dates = holidaysByYear[date.year] ?: when (val result = request { api.holidays(date.year) }) {
            is Outcome.Failure -> return@withLock result
            is Outcome.Success -> result.value
                .filter { it.global && "Public" in it.types }
                .groupBy({ it.date }, { it.localName })
                .mapValues { (_, names) -> names.distinct().joinToString(" y ") }
                .also { holidaysByYear[date.year] = it }
        }
        Outcome.Success(dates[date.toString()])
    }
}

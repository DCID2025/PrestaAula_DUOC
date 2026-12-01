package com.duoc.prestaaula.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duoc.prestaaula.data.local.entity.EquipmentEntity
import com.duoc.prestaaula.data.repository.EquipmentRepository
import com.duoc.prestaaula.data.repository.HolidayRepository
import com.duoc.prestaaula.data.repository.LoanRepository
import com.duoc.prestaaula.domain.model.Outcome
import com.duoc.prestaaula.domain.model.TimeBlocks
import com.duoc.prestaaula.domain.validation.Validators
import com.duoc.prestaaula.util.DateUtils
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface HolidayInfo {
    data object Loading : HolidayInfo
    data object Unavailable : HolidayInfo
    data class Ready(val name: String?) : HolidayInfo
}

data class ReservationUiState(
    val equipment: EquipmentEntity? = null,
    val loaded: Boolean = false,
    val date: Long = DateUtils.today(),
    val block: Int = 1,
    val course: String = "",
    val dateError: String? = null,
    val blockError: String? = null,
    val blockOk: Boolean = false,
    val checkingAvailability: Boolean = true,
    val canRetrySlot: Boolean = false,
    val holiday: HolidayInfo = HolidayInfo.Loading,
    val courseError: String? = null,
    val loading: Boolean = false,
    val generalError: String? = null,
    val completedMessage: String? = null
)

class ReservationViewModel(
    private val equipmentRepo: EquipmentRepository,
    private val loanRepo: LoanRepository,
    private val holidays: HolidayRepository,
    private val equipmentId: Long
) : ViewModel() {
    private val _ui = MutableStateFlow(ReservationUiState())
    val ui: StateFlow<ReservationUiState> = _ui.asStateFlow()
    private var slotJob: Job? = null
    private var holidayJob: Job? = null

    init {
        viewModelScope.launch {
            equipmentRepo.observeById(equipmentId).collect { equipment ->
                val previous = _ui.value
                _ui.update { it.copy(equipment = equipment, loaded = true) }
                if (previous.equipment?.status != equipment?.status) refreshAvailability()
            }
        }
        refreshAvailability()
        refreshHoliday()
    }

    fun onDateChange(epochDay: Long) {
        if (_ui.value.loading) return
        _ui.update { it.copy(date = epochDay, generalError = null) }
        refreshAvailability()
        refreshHoliday()
    }

    fun onBlockChange(number: Int) {
        if (_ui.value.loading) return
        _ui.update { it.copy(block = number, generalError = null) }
        refreshAvailability()
    }

    fun onCourseChange(v: String) = _ui.update { it.copy(course = v, courseError = Validators.course(v), generalError = null) }

    fun refreshAvailability() {
        slotJob?.cancel()
        val s = _ui.value
        val dateError = Validators.reservationDate(s.date, DateUtils.today())
        val blockError = if (TimeBlocks.all.none { it.number == s.block }) "Bloque horario no válido" else null
        val valid = dateError == null && blockError == null
        _ui.update {
            it.copy(dateError = dateError, blockError = blockError, blockOk = false,
                checkingAvailability = valid, canRetrySlot = false)
        }
        if (!valid) return
        slotJob = viewModelScope.launch {
            when (val result = loanRepo.checkSlot(equipmentId, s.date, s.block)) {
                is Outcome.Success -> _ui.update {
                    it.copy(blockOk = result.value == null, blockError = result.value, checkingAvailability = false)
                }
                is Outcome.Failure -> _ui.update {
                    it.copy(blockError = result.message, checkingAvailability = false, canRetrySlot = true)
                }
            }
        }
    }

    private fun refreshHoliday() {
        holidayJob?.cancel()
        _ui.update { it.copy(holiday = HolidayInfo.Loading) }
        val date = _ui.value.date
        holidayJob = viewModelScope.launch {
            val holiday = when (val result = holidays.holidayName(date)) {
                is Outcome.Success -> HolidayInfo.Ready(result.value)
                is Outcome.Failure -> HolidayInfo.Unavailable
            }
            _ui.update { it.copy(holiday = holiday) }
        }
    }

    fun submit() {
        val s = _ui.value
        if (s.loading || s.completedMessage != null || s.checkingAvailability || !s.blockOk || s.equipment == null) return
        val dateError = Validators.reservationDate(s.date, DateUtils.today())
        val courseError = Validators.course(s.course)
        if (dateError != null || courseError != null || s.blockError != null) {
            _ui.update { it.copy(dateError = dateError, courseError = courseError) }
            return
        }
        _ui.update { it.copy(loading = true, generalError = null) }
        viewModelScope.launch {
            when (val r = loanRepo.reserve(equipmentId, s.course, s.date, s.block)) {
                is Outcome.Success -> _ui.update {
                    it.copy(
                        loading = false,
                        completedMessage = "${s.equipment.displayName} (${s.equipment.internalCode}) " +
                            "reservado para el ${DateUtils.format(s.date)}, ${TimeBlocks.label(s.block)}."
                    )
                }
                is Outcome.Failure -> {
                    _ui.update { it.copy(loading = false, generalError = r.message) }
                    refreshAvailability()
                }
            }
        }
    }
}

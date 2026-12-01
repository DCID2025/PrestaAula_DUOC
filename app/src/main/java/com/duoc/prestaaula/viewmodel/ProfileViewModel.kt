package com.duoc.prestaaula.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duoc.prestaaula.data.local.entity.AvailabilityEntity
import com.duoc.prestaaula.data.repository.AvailabilityRepository
import com.duoc.prestaaula.domain.model.Outcome
import com.duoc.prestaaula.domain.validation.Validators
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val availability: List<AvailabilityEntity> = emptyList(),
    val day: Int = 1,
    val startBlock: Int = 1,
    val endBlock: Int = 1,
    val rangeError: String? = null,
    val message: String? = null,
    val error: String? = null,
    val working: Boolean = false,
    val loaded: Boolean = false
)

class ProfileViewModel(private val repo: AvailabilityRepository) : ViewModel() {
    private val _ui = MutableStateFlow(ProfileUiState())
    val ui: StateFlow<ProfileUiState> = _ui.asStateFlow()

    fun refresh() {
        if (_ui.value.working) return
        _ui.update { it.copy(working = true, error = null) }
        viewModelScope.launch {
            when (val result = repo.list()) {
                is Outcome.Success -> _ui.update { it.copy(availability = result.value, working = false, loaded = true) }
                is Outcome.Failure -> _ui.update { it.copy(error = result.message, working = false) }
            }
        }
    }

    fun onDayChange(d: Int) = _ui.update { it.copy(day = d, rangeError = null, message = null, error = null) }
    fun onStartChange(b: Int) = _ui.update {
        it.copy(startBlock = b, rangeError = Validators.availabilityRange(b, it.endBlock), message = null, error = null)
    }
    fun onEndChange(b: Int) = _ui.update {
        it.copy(endBlock = b, rangeError = Validators.availabilityRange(it.startBlock, b), message = null, error = null)
    }

    fun addAvailability() {
        val s = _ui.value
        if (s.working || !s.loaded) return
        val rangeError = Validators.availabilityRange(s.startBlock, s.endBlock)
            ?: if (s.availability.any { it.dayOfWeek == s.day && s.startBlock <= it.endBlock && s.endBlock >= it.startBlock }) {
                "Se superpone con un tramo ya registrado ese día"
            } else null
        if (rangeError != null) {
            _ui.update { it.copy(rangeError = rangeError) }
            return
        }
        _ui.update { it.copy(working = true, message = null, error = null) }
        viewModelScope.launch {
            when (val result = repo.add(s.day, s.startBlock, s.endBlock)) {
                is Outcome.Success -> _ui.update {
                    it.copy(
                        availability = (it.availability + result.value)
                            .sortedWith(compareBy({ item -> item.dayOfWeek }, { item -> item.startBlock })),
                        working = false, message = "Disponibilidad agregada", rangeError = null
                    )
                }
                is Outcome.Failure -> _ui.update { it.copy(working = false, error = result.message) }
            }
        }
    }

    fun removeAvailability(id: Long) {
        if (_ui.value.working) return
        _ui.update { it.copy(working = true, message = null, error = null) }
        viewModelScope.launch {
            when (val result = repo.remove(id)) {
                is Outcome.Success -> _ui.update { current ->
                    current.copy(availability = current.availability.filterNot { it.id == id }, working = false, message = "Disponibilidad eliminada")
                }
                is Outcome.Failure -> _ui.update { it.copy(working = false, error = result.message) }
            }
        }
    }
}

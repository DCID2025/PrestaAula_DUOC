package com.duoc.prestaaula.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duoc.prestaaula.data.local.entity.EquipmentEntity
import com.duoc.prestaaula.data.local.entity.LoanDetail
import com.duoc.prestaaula.data.local.entity.LoanStatus
import com.duoc.prestaaula.data.repository.EquipmentRepository
import com.duoc.prestaaula.data.repository.ResourcesRepository
import com.duoc.prestaaula.domain.model.Outcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EquipmentDetailUiState(
    val equipment: EquipmentEntity? = null,
    val history: List<LoanDetail> = emptyList(),
    val lastResponsible: LoanDetail? = null,
    val loaded: Boolean = false,
    val deleting: Boolean = false,
    val deleted: Boolean = false,
    val deleteError: String? = null
)

class EquipmentDetailViewModel(
    private val equipmentRepo: EquipmentRepository,
    resources: ResourcesRepository,
    private val equipmentId: Long
) : ViewModel() {
    private val deletion = MutableStateFlow(EquipmentDetailUiState())

    val uiState: StateFlow<EquipmentDetailUiState> = combine(
        resources.snapshots,
        deletion
    ) { snapshot, operation ->
        val history = snapshot.loans.filter { it.loan.equipmentId == equipmentId }
        operation.copy(
            equipment = snapshot.equipment.find { it.id == equipmentId },
            history = history,
            // Último retiro real, no simplemente la última fecha de una reserva.
            lastResponsible = history.filter {
                it.loan.status == LoanStatus.RETIRADA || it.loan.status == LoanStatus.DEVUELTA
            }.maxByOrNull { it.loan.pickedUpAt ?: 0L },
            loaded = true
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), EquipmentDetailUiState())

    fun delete() {
        if (deletion.value.deleting || deletion.value.deleted) return
        deletion.value = EquipmentDetailUiState(deleting = true)
        viewModelScope.launch {
            deletion.value = when (val result = equipmentRepo.delete(equipmentId)) {
                is Outcome.Success -> EquipmentDetailUiState(deleted = true)
                is Outcome.Failure -> EquipmentDetailUiState(deleteError = result.message)
            }
        }
    }
}

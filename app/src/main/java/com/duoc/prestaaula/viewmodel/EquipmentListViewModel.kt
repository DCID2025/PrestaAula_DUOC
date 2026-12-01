package com.duoc.prestaaula.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duoc.prestaaula.data.local.entity.EquipmentEntity
import com.duoc.prestaaula.data.local.entity.EquipmentStatus
import com.duoc.prestaaula.data.local.entity.LoanStatus
import com.duoc.prestaaula.data.repository.ResourcesRepository
import com.duoc.prestaaula.util.DateUtils
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

enum class SlotAvailability { LIBRE, OCUPADO, MANTENCION }

data class EquipmentItem(
    val equipment: EquipmentEntity,
    val slot: SlotAvailability,
    val holder: String?
)

data class EquipmentListUiState(
    val date: Long,
    val block: Int,
    val query: String,
    val items: List<EquipmentItem>
) {
    val freeCount: Int get() = items.count { it.slot == SlotAvailability.LIBRE }
}

class EquipmentListViewModel(resources: ResourcesRepository) : ViewModel() {
    private val date = MutableStateFlow(DateUtils.today())
    private val block = MutableStateFlow(1)
    private val query = MutableStateFlow("")

    val uiState: StateFlow<EquipmentListUiState> = combine(
        resources.snapshots,
        date,
        block,
        query
    ) { snapshot, d, b, q ->
        val term = q.trim()
        val occupied = snapshot.occupiedSlots.filter { it.dateEpochDay == d && it.block == b }
            .mapTo(mutableSetOf()) { it.equipmentId }
        val holders = snapshot.loans.filter {
            it.loan.dateEpochDay == d && it.loan.block == b &&
                it.loan.status in listOf(LoanStatus.RESERVADA, LoanStatus.RETIRADA)
        }.associate { it.loan.equipmentId to it.teacherName }
        val items = snapshot.equipment
            .filter { e ->
                term.isEmpty() || listOf(e.type, e.brand, e.internalCode).any { it.contains(term, ignoreCase = true) }
            }
            .map { e ->
                val slot = when {
                    e.status == EquipmentStatus.MANTENCION -> SlotAvailability.MANTENCION
                    e.id in occupied -> SlotAvailability.OCUPADO
                    e.status == EquipmentStatus.PRESTADO && d <= DateUtils.today() -> SlotAvailability.OCUPADO
                    else -> SlotAvailability.LIBRE
                }
                EquipmentItem(e, slot, holders[e.id])
            }
        EquipmentListUiState(d, b, q, items)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        EquipmentListUiState(DateUtils.today(), 1, "", emptyList())
    )

    fun onDateChange(epochDay: Long) { date.value = epochDay }
    fun onBlockChange(number: Int) { block.value = number }
    fun onQueryChange(value: String) { query.value = value }
}

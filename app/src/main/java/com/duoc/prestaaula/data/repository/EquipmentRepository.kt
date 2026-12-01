package com.duoc.prestaaula.data.repository

import com.duoc.prestaaula.data.local.entity.EquipmentStatus
import com.duoc.prestaaula.data.remote.EquipmentInput
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class EquipmentRepository(private val resources: ResourcesRepository) {
    fun observeById(id: Long) = resources.snapshots.map { snapshot -> snapshot.equipment.find { it.id == id } }

    suspend fun getById(id: Long) = observeById(id).first()

    suspend fun save(
        id: Long,
        type: String,
        brand: String,
        code: String,
        status: EquipmentStatus,
        notes: String
    ) = resources.change { authorization ->
        val input = EquipmentInput(type.trim(), brand.trim(), code.trim().uppercase(), status, notes.trim())
        if (id == 0L) createEquipment(authorization, input).id
        else updateEquipment(authorization, id, input).id
    }

    suspend fun delete(id: Long) = resources.change { deleteEquipment(it, id) }
}

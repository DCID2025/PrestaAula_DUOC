package com.duoc.prestaaula

import com.duoc.prestaaula.data.local.SnapshotCache
import com.duoc.prestaaula.data.local.entity.EquipmentEntity
import com.duoc.prestaaula.data.local.entity.EquipmentStatus
import com.duoc.prestaaula.data.local.entity.LoanDetail
import com.duoc.prestaaula.data.local.entity.LoanEntity
import com.duoc.prestaaula.data.local.entity.LoanStatus
import com.duoc.prestaaula.data.local.entity.ReturnCondition
import com.duoc.prestaaula.data.local.entity.Role
import com.duoc.prestaaula.data.remote.AuthSession
import com.duoc.prestaaula.data.remote.OccupiedSlot
import com.duoc.prestaaula.data.remote.ResourcesApi
import com.duoc.prestaaula.data.remote.ResourcesSnapshot
import com.duoc.prestaaula.data.remote.UsersApi
import com.duoc.prestaaula.data.repository.AvailabilityRepository
import com.duoc.prestaaula.data.repository.EquipmentRepository
import com.duoc.prestaaula.data.repository.LoanRepository
import com.duoc.prestaaula.data.repository.ResourcesRepository
import com.duoc.prestaaula.data.repository.UserRepository
import com.duoc.prestaaula.data.session.SessionManager
import com.duoc.prestaaula.data.session.SessionStorage
import com.duoc.prestaaula.domain.model.UserProfile
import com.duoc.prestaaula.util.DateUtils
import io.mockk.coEvery
import io.mockk.mockk

internal val teacher = UserProfile(10, "Ana Pérez", "ana@colegio.cl", Role.DOCENTE)
internal val account = AuthSession("docente", teacher)
internal const val AUTH = "Bearer docente"
internal val projector = EquipmentEntity(1, "Proyector", "Epson", "PY-001")
internal val notebook = EquipmentEntity(2, "Notebook", "HP", "NB-001", EquipmentStatus.PRESTADO)
internal val tablet = EquipmentEntity(3, "Tablet", "Samsung", "TB-001", EquipmentStatus.MANTENCION)

internal fun loan(
    id: Long,
    equipment: EquipmentEntity = projector,
    status: LoanStatus = LoanStatus.RESERVADA,
    date: Long = DateUtils.today(),
    block: Int = 1,
    pickup: Long? = null,
    condition: ReturnCondition? = null
) = LoanDetail(
    LoanEntity(
        id, equipment.id, teacher.id, "5° Básico A", date, block, status,
        pickedUpAt = pickup, returnedAt = pickup?.plus(10), returnCondition = condition
    ),
    equipment.type, equipment.brand, equipment.internalCode, teacher.name
)

internal fun snapshot(
    equipment: List<EquipmentEntity> = listOf(projector, notebook, tablet),
    loans: List<LoanDetail> = emptyList(),
    slots: List<OccupiedSlot> = emptyList()
) = ResourcesSnapshot(equipment, loans, slots)

internal class MemorySession(var stored: AuthSession? = null) : SessionStorage {
    override fun read() = stored
    override fun write(session: AuthSession?) { stored = session }
}

internal class TestGraph(initialSession: AuthSession? = account) {
    val storage = MemorySession(initialSession)
    val session = SessionManager(storage)
    val usersApi = mockk<UsersApi>()
    val resourcesApi = mockk<ResourcesApi>()
    val cache = mockk<SnapshotCache>()
    val resources = ResourcesRepository(resourcesApi, session, cache)
    val users = UserRepository(usersApi)
    val equipment = EquipmentRepository(resources)
    val loans = LoanRepository(resources)
    val availability = AvailabilityRepository(usersApi, session)

    init {
        coEvery { cache.read(any()) } returns null
        coEvery { cache.write(any(), any()) } returns Unit
        coEvery { resourcesApi.overview(any()) } returns snapshot()
    }
}

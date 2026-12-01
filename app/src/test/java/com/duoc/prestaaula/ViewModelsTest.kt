package com.duoc.prestaaula

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.duoc.prestaaula.data.local.entity.AvailabilityEntity
import com.duoc.prestaaula.data.local.entity.EquipmentStatus
import com.duoc.prestaaula.data.local.entity.LoanStatus
import com.duoc.prestaaula.data.local.entity.ReturnCondition
import com.duoc.prestaaula.data.remote.AvailabilityInput
import com.duoc.prestaaula.data.remote.Credentials
import com.duoc.prestaaula.data.remote.HolidaysApi
import com.duoc.prestaaula.data.remote.OccupiedSlot
import com.duoc.prestaaula.data.remote.Registration
import com.duoc.prestaaula.data.remote.ReservationInput
import com.duoc.prestaaula.data.remote.ReturnResult
import com.duoc.prestaaula.data.remote.SavedId
import com.duoc.prestaaula.data.remote.SlotResult
import com.duoc.prestaaula.data.repository.HolidayRepository
import com.duoc.prestaaula.util.DateUtils
import com.duoc.prestaaula.viewmodel.EquipmentDetailViewModel
import com.duoc.prestaaula.viewmodel.EquipmentFormViewModel
import com.duoc.prestaaula.viewmodel.EquipmentListViewModel
import com.duoc.prestaaula.viewmodel.HolidayInfo
import com.duoc.prestaaula.viewmodel.LoanDetailViewModel
import com.duoc.prestaaula.viewmodel.LoanFilter
import com.duoc.prestaaula.viewmodel.LoansViewModel
import com.duoc.prestaaula.viewmodel.LoginViewModel
import com.duoc.prestaaula.viewmodel.ProfileViewModel
import com.duoc.prestaaula.viewmodel.RegisterViewModel
import com.duoc.prestaaula.viewmodel.ReportsViewModel
import com.duoc.prestaaula.viewmodel.ReservationViewModel
import com.duoc.prestaaula.viewmodel.ReturnViewModel
import com.duoc.prestaaula.viewmodel.SessionState
import com.duoc.prestaaula.viewmodel.SessionViewModel
import com.duoc.prestaaula.viewmodel.SlotAvailability
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelsTest {
    private val main = StandardTestDispatcher()
    private val viewModels = mutableListOf<ViewModel>()

    @Before fun setUp() { Dispatchers.setMain(main) }

    @After fun tearDown() {
        viewModels.forEach { it.viewModelScope.cancel() }
        Dispatchers.resetMain()
    }

    @Test
    fun loginValidaCamposEvitaDobleEnvioYMantieneSesion() = runTest {
        val graph = TestGraph(null)
        val sessionVm = keep(SessionViewModel(graph.users, graph.session))
        val vm = keep(LoginViewModel(graph.users, graph.session))
        runCurrent()
        assertEquals(SessionState.LoggedOut, sessionVm.state.value)
        vm.submit()
        assertNotNull(vm.ui.value.emailError)
        assertNotNull(vm.ui.value.passwordError)
        vm.togglePasswordVisibility()
        assertTrue(vm.ui.value.passwordVisible)
        vm.onEmailChange("ANA@colegio.cl")
        vm.onPasswordChange("Mala1234")
        coEvery { graph.usersApi.login(Credentials(teacher.email, "Mala1234")) } throws httpError(401, "Datos incorrectos")
        vm.submit()
        vm.submit()
        runCurrent()
        assertEquals("Datos incorrectos", vm.ui.value.generalError)
        coVerify(exactly = 1) { graph.usersApi.login(any()) }
        coEvery { graph.usersApi.login(Credentials(teacher.email, "Clave123")) } returns account
        vm.onPasswordChange("Clave123")
        vm.submit()
        runCurrent()
        assertEquals(SessionState.LoggedIn(teacher), sessionVm.state.value)
        coEvery { graph.usersApi.logout(AUTH) } returns Unit
        sessionVm.logout()
        sessionVm.logout()
        runCurrent()
        assertEquals(SessionState.LoggedOut, sessionVm.state.value)
        coVerify(exactly = 1) { graph.usersApi.logout(AUTH) }
    }

    @Test
    fun registroValidaConfirmacionYPropagaCorreoDuplicado() = runTest {
        val graph = TestGraph(null)
        val vm = keep(RegisterViewModel(graph.users, graph.session))
        vm.submit()
        assertNotNull(vm.ui.value.nameError)
        vm.onNameChange(teacher.name)
        vm.onEmailChange(teacher.email)
        vm.onPasswordChange("Clave123")
        vm.onConfirmChange("Distinta1")
        assertNotNull(vm.ui.value.confirmError)
        vm.onPasswordChange("Nueva123")
        vm.onConfirmChange("Nueva123")
        vm.togglePasswordVisibility()
        assertTrue(vm.ui.value.passwordVisible)
        val request = Registration(teacher.name, teacher.email, "Nueva123")
        coEvery { graph.usersApi.register(request) } throws httpError(409, "Correo duplicado")
        vm.submit()
        vm.submit()
        runCurrent()
        assertEquals("Correo duplicado", vm.ui.value.generalError)
        coEvery { graph.usersApi.register(request) } returns account
        vm.submit()
        runCurrent()
        assertEquals(account, graph.session.current.value)
    }

    @Test
    fun filtraInventarioPorBloqueEstadoYBusqueda() = runTest {
        val graph = TestGraph()
        val today = DateUtils.today()
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(
            loans = listOf(loan(10)), slots = listOf(OccupiedSlot(1, today, 1))
        )
        val vm = keep(EquipmentListViewModel(graph.resources))
        watch(vm.uiState)
        graph.resources.refresh()
        runCurrent()
        assertEquals(listOf(SlotAvailability.OCUPADO, SlotAvailability.OCUPADO, SlotAvailability.MANTENCION),
            vm.uiState.value.items.map { it.slot })
        assertEquals(teacher.name, vm.uiState.value.items.first().holder)
        vm.onBlockChange(2)
        vm.onDateChange(today + 1)
        vm.onQueryChange(" hP ")
        runCurrent()
        assertEquals(notebook, vm.uiState.value.items.single().equipment)
        assertEquals(1, vm.uiState.value.freeCount)
        assertNull(vm.uiState.value.items.single().holder)
    }

    @Test
    fun buscaUltimoRetiroRealYPermiteBorrarUnEquipo() = runTest {
        val graph = TestGraph()
        val loans = listOf(loan(3), loan(1, status = LoanStatus.DEVUELTA, pickup = 200), loan(2, status = LoanStatus.RETIRADA, pickup = 100))
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(loans = loans)
        val vm = keep(EquipmentDetailViewModel(graph.equipment, graph.resources, 1))
        watch(vm.uiState)
        graph.resources.refresh()
        runCurrent()
        assertEquals(1L, vm.uiState.value.lastResponsible?.loan?.id)
        coEvery { graph.resourcesApi.deleteEquipment(AUTH, 1) } throws httpError(409, "Tiene historial")
        vm.delete()
        vm.delete()
        runCurrent()
        assertEquals("Tiene historial", vm.uiState.value.deleteError)
        coEvery { graph.resourcesApi.deleteEquipment(AUTH, 1) } returns Unit
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(listOf(notebook, tablet))
        vm.delete()
        runCurrent()
        assertTrue(vm.uiState.value.deleted)
        assertNull(vm.uiState.value.equipment)
    }

    @Test
    fun formularioEquipoCargaYValidaAntesDeGuardar() = runTest {
        val graph = TestGraph()
        graph.resources.refresh()
        val vm = keep(EquipmentFormViewModel(graph.equipment, 0))
        vm.submit()
        assertNotNull(vm.ui.value.typeError)
        assertNotNull(vm.ui.value.brandError)
        vm.onTypeChange("Tablet")
        vm.onBrandChange("Samsung")
        vm.onNotesChange("Nueva")
        vm.onCodeChange("tb-001")
        coEvery { graph.resourcesApi.createEquipment(AUTH, any()) } throws httpError(409, "El código ya existe")
        vm.submit()
        vm.submit()
        runCurrent()
        assertEquals("El código ya existe", vm.ui.value.codeError)
        vm.onCodeChange("tb-004")
        coEvery { graph.resourcesApi.createEquipment(AUTH, any()) } returns SavedId(4)
        vm.submit()
        runCurrent()
        assertTrue(vm.ui.value.saved)

        val editVm = keep(EquipmentFormViewModel(graph.equipment, 2))
        val missingVm = keep(EquipmentFormViewModel(graph.equipment, 999))
        runCurrent()
        assertEquals("HP", editVm.ui.value.brand)
        assertEquals(EquipmentStatus.PRESTADO, editVm.ui.value.currentStatus)
        assertEquals("Equipo no encontrado", missingVm.ui.value.generalError)
        editVm.onStatusChange(EquipmentStatus.MANTENCION)
        coEvery { graph.resourcesApi.updateEquipment(AUTH, 2, any()) } throws IOException()
        editVm.submit()
        runCurrent()
        assertNotNull(editVm.ui.value.generalError)
    }

    @Test
    fun reservaIgnoraConsultasAnterioresYElFalloDelCalendario() = runTest {
        val graph = TestGraph()
        val holidaysApi = mockk<HolidaysApi>()
        coEvery { holidaysApi.holidays(any()) } throws IOException()
        val day = DateUtils.today()
        coEvery { graph.resourcesApi.checkSlot(AUTH, 1, day, 1) } coAnswers {
            delay(500)
            SlotResult("Ocupado")
        }
        coEvery { graph.resourcesApi.checkSlot(AUTH, 1, day, 2) } returns SlotResult(null)
        graph.resources.refresh()
        val vm = keep(ReservationViewModel(graph.equipment, graph.loans, HolidayRepository(holidaysApi), 1))
        runCurrent()
        vm.onBlockChange(2)
        advanceTimeBy(600)
        runCurrent()
        assertTrue(vm.ui.value.blockOk)
        assertEquals(HolidayInfo.Unavailable, vm.ui.value.holiday)
        vm.submit()
        assertNotNull(vm.ui.value.courseError)
        vm.onDateChange(day - 1)
        assertNotNull(vm.ui.value.dateError)
        vm.onDateChange(day)
        vm.onBlockChange(9)
        assertNotNull(vm.ui.value.blockError)
        vm.onBlockChange(2)
        vm.onCourseChange("5° Básico A")
        val input = ReservationInput(1, "5° Básico A", day, 2)
        coEvery { graph.resourcesApi.reserve(AUTH, input) } throws httpError(409, "Bloque ocupado")
        runCurrent()
        vm.submit()
        vm.submit()
        runCurrent()
        assertEquals("Bloque ocupado", vm.ui.value.generalError)
        coEvery { graph.resourcesApi.reserve(AUTH, input) } returns SavedId(85)
        vm.submit()
        runCurrent()
        assertTrue(vm.ui.value.completedMessage!!.contains("PY-001"))
        coVerify(exactly = 2) { graph.resourcesApi.reserve(AUTH, input) }
    }

    @Test
    fun permiteReintentarElBloqueCuandoFallaLaRed() = runTest {
        val graph = TestGraph()
        val holidaysApi = mockk<HolidaysApi>()
        coEvery { holidaysApi.holidays(any()) } returns emptyList()
        coEvery { graph.resourcesApi.checkSlot(AUTH, 1, any(), 1) } throws IOException()
        graph.resources.refresh()
        val vm = keep(ReservationViewModel(graph.equipment, graph.loans, HolidayRepository(holidaysApi), 1))
        runCurrent()
        assertTrue(vm.ui.value.canRetrySlot)
        assertEquals(HolidayInfo.Ready(null), vm.ui.value.holiday)
        coEvery { graph.resourcesApi.checkSlot(AUTH, 1, any(), 1) } returns SlotResult("Reservado")
        vm.refreshAvailability()
        runCurrent()
        assertFalse(vm.ui.value.blockOk)
        assertEquals("Reservado", vm.ui.value.blockError)
    }

    @Test
    fun filtraPrestamosRegistraRetiroYRespondeAlErrorDeCancelacion() = runTest {
        val graph = TestGraph()
        val reserved = loan(1)
        val returned = loan(2, status = LoanStatus.DEVUELTA)
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(loans = listOf(reserved, returned))
        graph.resources.refresh()
        val listVm = keep(LoansViewModel(graph.loans))
        val detailVm = keep(LoanDetailViewModel(graph.loans, 1))
        watch(listVm.uiState)
        runCurrent()
        assertEquals(2, listVm.uiState.value.loans.size)
        listVm.onFilterChange(LoanFilter.DEVUELTAS)
        runCurrent()
        assertEquals(returned, listVm.uiState.value.loans.single())
        assertEquals(reserved, detailVm.ui.value.detail)
        coEvery { graph.resourcesApi.pickup(AUTH, 1) } returns Unit
        detailVm.pickup()
        detailVm.pickup()
        runCurrent()
        assertTrue(detailVm.ui.value.pickupDone)
        detailVm.clearMessage()
        assertNull(detailVm.ui.value.message)
        coEvery { graph.resourcesApi.cancel(AUTH, 1) } throws httpError(409, "No se puede cancelar")
        detailVm.cancel()
        runCurrent()
        assertTrue(detailVm.ui.value.messageIsError)
        assertEquals("No se puede cancelar", detailVm.ui.value.message)
    }

    @Test
    fun validaFotoYObservacionesAntesDeDevolverConIncidencia() = runTest {
        val graph = TestGraph()
        val pickedUp = loan(1, status = LoanStatus.RETIRADA)
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(loans = listOf(pickedUp))
        graph.resources.refresh()
        val vm = keep(ReturnViewModel(graph.loans, 1))
        runCurrent()
        vm.onConditionChange(ReturnCondition.CON_DANOS)
        vm.submit()
        assertNotNull(vm.ui.value.photoError)
        assertNotNull(vm.ui.value.observationsError)
        vm.onObservationsChange("Pantalla rota")
        vm.onCameraMessage("Permiso denegado")
        assertNotNull(vm.ui.value.cameraMessage)
        vm.onPhotoCaptured("borrador.jpg")
        vm.onPhotoRemoved()
        assertNull(vm.ui.value.photoPath)
        val photo = File.createTempFile("prestaaula", ".jpg")
        photo.writeBytes(byteArrayOf(-1, -40, -1, 0))
        vm.onPhotoCaptured(photo.path)
        coEvery { graph.resourcesApi.returnLoan(AUTH, 1, any(), any(), any()) } returns ReturnResult(true)
        vm.submit()
        vm.submit()
        vm.ui.first { !it.loading }
        assertTrue(vm.ui.value.completed)
        assertNotNull(vm.ui.value.incidentNotice)
        assertFalse(photo.exists())
    }

    @Test
    fun dejaReintentarUnaDevolucionSinIncidencia() = runTest {
        val graph = TestGraph()
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(loans = listOf(loan(1, status = LoanStatus.RETIRADA)))
        graph.resources.refresh()
        val vm = keep(ReturnViewModel(graph.loans, 1))
        runCurrent()
        coEvery { graph.resourcesApi.returnLoan(AUTH, 1, any(), any(), null) } throws IOException()
        vm.submit()
        runCurrent()
        assertNotNull(vm.ui.value.generalError)
        coEvery { graph.resourcesApi.returnLoan(AUTH, 1, any(), any(), null) } returns ReturnResult(false)
        vm.submit()
        runCurrent()
        assertTrue(vm.ui.value.completed)
        assertNull(vm.ui.value.incidentNotice)
    }

    @Test
    fun perfilValidaTramosYReflejaLoGuardadoEnServidor() = runTest {
        val graph = TestGraph()
        val item = AvailabilityEntity(1, teacher.id, 1, 1, 2)
        val vm = keep(ProfileViewModel(graph.availability))
        coEvery { graph.usersApi.availability(AUTH) } throws IOException()
        vm.refresh()
        runCurrent()
        assertNotNull(vm.ui.value.error)
        coEvery { graph.usersApi.availability(AUTH) } returns listOf(item)
        vm.refresh()
        runCurrent()
        vm.onStartChange(2)
        vm.addAvailability()
        assertNotNull(vm.ui.value.rangeError)
        vm.onEndChange(2)
        vm.addAvailability()
        assertTrue(vm.ui.value.rangeError!!.contains("superpone"))
        vm.onDayChange(2)
        val newItem = item.copy(id = 2, dayOfWeek = 2, startBlock = 2)
        coEvery { graph.usersApi.addAvailability(AUTH, AvailabilityInput(2, 2, 2)) } returns newItem
        vm.addAvailability()
        runCurrent()
        assertEquals(listOf(item, newItem), vm.ui.value.availability)
        coEvery { graph.usersApi.removeAvailability(AUTH, 2) } throws httpError(404)
        vm.removeAvailability(2)
        runCurrent()
        assertNotNull(vm.ui.value.error)
        coEvery { graph.usersApi.removeAvailability(AUTH, 2) } returns Unit
        vm.removeAvailability(2)
        runCurrent()
        assertEquals(listOf(item), vm.ui.value.availability)
    }

    @Test
    fun reportesCalculanUsoIncidenciasYPrestamosActivos() = runTest {
        val graph = TestGraph()
        val damaged = loan(3, status = LoanStatus.DEVUELTA, pickup = 100, condition = ReturnCondition.CON_DANOS)
        val all = listOf(loan(1), loan(2, notebook, LoanStatus.RETIRADA), damaged,
            loan(4, tablet, LoanStatus.CANCELADA), loan(5, status = LoanStatus.DEVUELTA, condition = ReturnCondition.BUEN_ESTADO))
        coEvery { graph.resourcesApi.overview(AUTH) } returns snapshot(loans = all)
        val vm = keep(ReportsViewModel(graph.resources))
        watch(vm.uiState)
        graph.resources.refresh()
        runCurrent()
        val report = vm.uiState.value
        assertEquals(3, report.totalEquipment)
        assertEquals(1, report.available)
        assertEquals(1, report.lent)
        assertEquals(1, report.maintenance)
        assertEquals(2, report.activeLoans)
        assertEquals(4, report.totalLoans)
        assertEquals(3, report.mostUsed.first().total)
        assertEquals(1, report.frequentIncidents.single().incidents)
        assertEquals(damaged, report.incidents.single())
    }

    private fun <T : ViewModel> keep(vm: T): T = vm.also(viewModels::add)

    private fun TestScope.watch(state: StateFlow<*>) {
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { state.collect {} }
    }
}

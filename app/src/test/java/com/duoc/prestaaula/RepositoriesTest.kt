package com.duoc.prestaaula

import com.duoc.prestaaula.data.local.entity.AvailabilityEntity
import com.duoc.prestaaula.data.local.entity.EquipmentStatus
import com.duoc.prestaaula.data.local.entity.ReturnCondition
import com.duoc.prestaaula.data.remote.AuthSession
import com.duoc.prestaaula.data.remote.AvailabilityInput
import com.duoc.prestaaula.data.remote.Credentials
import com.duoc.prestaaula.data.remote.EquipmentInput
import com.duoc.prestaaula.data.remote.HolidaysApi
import com.duoc.prestaaula.data.remote.PublicHoliday
import com.duoc.prestaaula.data.remote.Registration
import com.duoc.prestaaula.data.remote.ReservationInput
import com.duoc.prestaaula.data.remote.ReturnResult
import com.duoc.prestaaula.data.remote.SavedId
import com.duoc.prestaaula.data.remote.SlotResult
import com.duoc.prestaaula.data.remote.UsersApi
import com.duoc.prestaaula.data.remote.request
import com.duoc.prestaaula.data.repository.HolidayRepository
import com.duoc.prestaaula.data.repository.ResourcesSync
import com.duoc.prestaaula.data.repository.UserRepository
import com.duoc.prestaaula.domain.model.Outcome
import com.google.gson.JsonSyntaxException
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory

internal fun httpError(status: Int, message: String? = null): HttpException {
    val json = message?.let { """{"message":"$it"}""" } ?: """{"status":$status}"""
    return HttpException(Response.error<Unit>(status, json.toResponseBody("application/json".toMediaType())))
}

class RepositoriesTest {
    @Test
    fun enviaCredencialesNormalizadasYRevocaToken() = runTest {
        val graph = TestGraph()
        coEvery { graph.usersApi.login(Credentials("ana@colegio.cl", "Clave123")) } returns account
        coEvery { graph.usersApi.register(Registration("Ana Pérez", "ana@colegio.cl", "Clave123")) } returns account
        coEvery { graph.usersApi.logout(AUTH) } returns Unit

        assertEquals(Outcome.Success(account), graph.users.login(" ANA@colegio.CL ", "Clave123"))
        assertEquals(Outcome.Success(account), graph.users.registerTeacher(" Ana Pérez ", " ANA@colegio.cl ", "Clave123"))
        assertEquals(Outcome.Success(Unit), graph.users.logout(account.token))
    }

    @Test
    fun disponibilidadUsaElTokenYVenceLaSesionAnteUn401() = runTest {
        val graph = TestGraph()
        val availability = AvailabilityEntity(3, teacher.id, 1, 2, 4)
        coEvery { graph.usersApi.availability(AUTH) } returns listOf(availability)
        coEvery { graph.usersApi.addAvailability(AUTH, AvailabilityInput(1, 2, 4)) } returns availability
        coEvery { graph.usersApi.removeAvailability(AUTH, 3) } throws httpError(401, "Sesión vencida")
        assertEquals(Outcome.Success(listOf(availability)), graph.availability.list())
        assertEquals(Outcome.Success(availability), graph.availability.add(1, 2, 4))
        assertEquals(Outcome.Failure("Sesión vencida"), graph.availability.remove(3))
        assertNull(graph.session.current.value)
        assertNull(graph.storage.stored)
        assertTrue(graph.availability.list() is Outcome.Failure)
    }

    @Test
    fun unErrorDeUnaSesionAnteriorNoCierraLaSesionNueva() {
        val graph = TestGraph()
        val next = AuthSession("nuevo", teacher.copy(id = 11))
        graph.session.login(next)
        assertNull(graph.session.logout(account.token))
        assertEquals(next, graph.storage.stored)
        assertEquals(next, graph.session.logout(next.token))
        assertNull(graph.session.logout())
    }

    @Test
    fun conservaLaCopiaLocalYRestableceSincronizacion() = runTest {
        val graph = TestGraph()
        val local = snapshot(equipment = listOf(tablet))
        val live = snapshot(equipment = listOf(projector))
        coEvery { graph.cache.read(teacher) } returns local
        coEvery { graph.resourcesApi.overview(AUTH) } throws IOException("red caída")
        graph.resources.refresh()
        val offline = graph.resources.sync.first()
        assertEquals(local, offline.snapshot)
        assertNotNull(offline.error)

        coEvery { graph.resourcesApi.overview(AUTH) } returns live
        graph.resources.refresh()
        assertEquals(ResourcesSync(live), graph.resources.sync.first())
        assertEquals(projector, graph.equipment.getById(1))
        assertNull(graph.equipment.getById(999))
        coVerify { graph.cache.write(teacher, live) }
        graph.session.login(AuthSession("distinto", teacher.copy(id = 12)))
        assertEquals(ResourcesSync(), graph.resources.sync.first())
        graph.session.logout()
        graph.resources.refresh()
        assertEquals(ResourcesSync(), graph.resources.sync.first())
    }

    @Test
    fun actualizaElInventarioTrasCrearEditarYEliminar() = runTest {
        val graph = TestGraph()
        val current = projector.copy(brand = "Marca nueva")
        val input = EquipmentInput("Proyector", "Marca nueva", "PY-001", EquipmentStatus.DISPONIBLE, "Nota")
        coEvery { graph.resourcesApi.createEquipment(AUTH, input) } returns SavedId(1)
        coEvery { graph.resourcesApi.updateEquipment(AUTH, 1, input) } returns SavedId(1)
        coEvery { graph.resourcesApi.deleteEquipment(AUTH, 1) } returns Unit
        coEvery { graph.resourcesApi.overview(AUTH) } returnsMany listOf(snapshot(), snapshot(listOf(current)), snapshot(emptyList()))

        assertEquals(Outcome.Success(1L), graph.equipment.save(0, " Proyector ", "Marca nueva", "py-001", input.status, " Nota "))
        assertEquals(Outcome.Success(1L), graph.equipment.save(1, "Proyector", "Marca nueva", "PY-001", input.status, "Nota"))
        assertEquals(current, graph.equipment.getById(1))
        assertEquals(Outcome.Success(Unit), graph.equipment.delete(1))
        assertNull(graph.equipment.getById(1))
        coVerify(exactly = 3) { graph.resourcesApi.overview(AUTH) }
    }

    @Test
    fun consultaCreaRetiraYCancelaPrestamos() = runTest {
        val graph = TestGraph()
        coEvery { graph.resourcesApi.checkSlot(AUTH, 1, 20, 2) } returns SlotResult(null)
        coEvery { graph.resourcesApi.reserve(AUTH, ReservationInput(1, "Curso", 20, 2)) } returns SavedId(5)
        coEvery { graph.resourcesApi.pickup(AUTH, 5) } returns Unit
        coEvery { graph.resourcesApi.cancel(AUTH, 5) } throws httpError(409, "Ya fue retirada")

        assertEquals(Outcome.Success(null), graph.loans.checkSlot(1, 20, 2))
        assertEquals(Outcome.Success(5L), graph.loans.reserve(1, " Curso ", 20, 2))
        assertEquals(Outcome.Success(Unit), graph.loans.pickup(5))
        assertEquals(Outcome.Failure("Ya fue retirada"), graph.loans.cancel(5))
        coVerify(exactly = 2) { graph.resourcesApi.overview(AUTH) }
    }

    @Test
    fun enviaDevolucionConFotoYRechazaArchivosInvalidos() = runTest {
        val graph = TestGraph()
        coEvery { graph.resourcesApi.returnLoan(AUTH, 5, any(), any(), any()) } answers {
            ReturnResult(arg<okhttp3.MultipartBody.Part?>(4) != null)
        }
        val file = File.createTempFile("prestaaula", ".jpg")
        try {
            assertTrue(graph.loans.returnLoan(5, ReturnCondition.CON_DANOS, "Pantalla rota", file.path) is Outcome.Failure)
            file.writeBytes(byteArrayOf(-1, -40, -1, 0))
            assertEquals(Outcome.Success(true), graph.loans.returnLoan(5, ReturnCondition.CON_DANOS, "Pantalla rota", file.path))
            assertEquals(Outcome.Success(false), graph.loans.returnLoan(5, ReturnCondition.BUEN_ESTADO, "", null))
            java.io.RandomAccessFile(file, "rw").use { it.setLength(11L * 1024 * 1024) }
            assertEquals(
                Outcome.Failure("La fotografía supera los 10 MB"),
                graph.loans.returnLoan(5, ReturnCondition.CON_DANOS, "Pantalla rota", file.path)
            )
        } finally {
            file.delete()
        }
    }

    @Test
    fun limitaElCalendarioALosFeriadosNacionalesYReutilizaLaConsulta() = runTest {
        val api = mockk<HolidaysApi>()
        coEvery { api.holidays(2026) } returns listOf(
            PublicHoliday("2026-12-25", "Navidad", true, listOf("Public")),
            PublicHoliday("2026-12-25", "Navidad", true, listOf("Public")),
            PublicHoliday("2026-12-26", "Feriado regional", false, listOf("Public")),
            PublicHoliday("2026-12-27", "Conmemoración", true, listOf("Observance"))
        )
        coEvery { api.holidays(2027) } throws IOException()
        val holidays = HolidayRepository(api)
        fun day(year: Int, month: Int, date: Int) = LocalDate.of(year, month, date).toEpochDay()
        assertEquals(Outcome.Success("Navidad"), holidays.holidayName(day(2026, 12, 25)))
        assertEquals(Outcome.Success(null), holidays.holidayName(day(2026, 12, 26)))
        assertEquals(Outcome.Success(null), holidays.holidayName(day(2026, 12, 27)))
        assertTrue(holidays.holidayName(day(2027, 1, 1)) is Outcome.Failure)
        coVerify(exactly = 1) { api.holidays(2026) }
    }

    @Test
    fun recuperaMensajesHttpYConservaLaCancelacionDeCorrutina() = runTest {
        assertEquals(Outcome.Failure("Código duplicado"), request { throw httpError(409, "Código duplicado") })
        listOf(401, 403, 404, 413, 400, 500, 503).forEach { status ->
            assertTrue(request { throw httpError(status) } is Outcome.Failure)
        }
        assertEquals(
            Outcome.Failure("El servicio entregó una respuesta inválida"),
            request { throw JsonSyntaxException("json inválido") }
        )
        val cancelled = CancellationException()
        try {
            request<Unit> { throw cancelled }
            error("Debía propagarse la cancelación")
        } catch (error: CancellationException) {
            assertSame(cancelled, error)
        }
    }

    @Test
    fun retrofitSerializaCredencialesYDecodificaLaSesion() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(
                """{"token":"docente","user":{"id":10,"name":"Ana Pérez","email":"ana@colegio.cl","role":"DOCENTE"}}"""
            ))
            server.enqueue(MockResponse().setResponseCode(204))
            val api = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create())
                .build().create(UsersApi::class.java)
            val repo = UserRepository(api)
            assertEquals(Outcome.Success(account), repo.login("ANA@colegio.cl", "Clave123"))
            val login = server.takeRequest()
            assertEquals("/api/auth/login", login.path)
            assertTrue(login.body.readUtf8().contains("ana@colegio.cl"))
            assertEquals(Outcome.Success(Unit), repo.logout(account.token))
            val logout = server.takeRequest()
            assertEquals("DELETE", logout.method)
            assertEquals(AUTH, logout.getHeader("Authorization"))
        }
    }

    @Test
    fun retrofitConsultaFeriadosDeChileSinEnviarLaSesionDePrestaAula() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(
                """[{"date":"2026-12-25","localName":"Navidad","global":true,"types":["Public"]}]"""
            ))
            val api = Retrofit.Builder().baseUrl(server.url("/")).addConverterFactory(GsonConverterFactory.create())
                .build().create(HolidaysApi::class.java)
            val christmas = LocalDate.of(2026, 12, 25).toEpochDay()
            assertEquals(Outcome.Success("Navidad"), HolidayRepository(api).holidayName(christmas))
            val call = server.takeRequest()
            assertEquals("/api/v3/PublicHolidays/2026/CL", call.path)
            assertNull(call.getHeader("Authorization"))
        }
    }
}

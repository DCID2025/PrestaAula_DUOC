package com.duoc.prestaaula

import com.duoc.prestaaula.red.*
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.*
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import io.mockk.coEvery
import io.mockk.mockk
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EduForalTest {
    @Test fun rutasJsonYEstadosHttp() = runBlocking {
        MockWebServer().use { server ->
            val repo = EquiposRemotosRepository(ConexionEduForal.crear(server.url("/api/practica/v1/").toString()))
            val json = """{"id":2,"nombre":"Proyector","disponible":false,"ubicacion":null}"""
            server.enqueue(MockResponse().setBody("""{"equipos":[$json]}"""))
            val equipo = repo.listar().single()
            assertEquals("/api/practica/v1/equipos", server.takeRequest().path)
            assertNull(equipo.ubicacion)
            server.enqueue(MockResponse().setBody(json))
            assertEquals(equipo, repo.obtener(2))
            assertEquals("/api/practica/v1/equipos/2", server.takeRequest().path)
            server.enqueue(MockResponse().setBody("""{"equipos":[]}"""))
            assertEquals(EstadoRemoto.Vacio, resolverConsulta { repo.listar("tablet", true) })
            assertEquals("/api/practica/v1/equipos?q=tablet&disponible=true", server.takeRequest().path)
            server.enqueue(MockResponse().setResponseCode(404))
            assertEquals(EstadoRemoto.Error("El registro que buscas no está en el catálogo."),
                resolverConsulta { repo.obtener(99999) })
            server.enqueue(MockResponse().setResponseCode(400))
            assertEquals(EstadoRemoto.Error("Revisa el filtro ingresado."), resolverConsulta { repo.listar() })
        }
    }

    @Test fun reintentoConservaLosFiltrosTrasDesconexion() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val api = mockk<EduForalApi>()
            val vm = EquiposPracticaViewModel(EquiposRemotosRepository(api))
            coEvery { api.listarEquipos("Notebook", true) } throws IOException()
            vm.buscar(" Notebook ", true)
            runCurrent()
            assertTrue(vm.lista.value is EstadoRemoto.Error)
            val equipo = EquipoDto(1, "Notebook", true, null)
            coEvery { api.listarEquipos("Notebook", true) } returns CatalogoEquiposDto(listOf(equipo))
            vm.reintentar()
            runCurrent()
            assertEquals(EstadoRemoto.Datos(listOf(equipo)), vm.lista.value)
        } finally {
            Dispatchers.resetMain()
        }
    }
}

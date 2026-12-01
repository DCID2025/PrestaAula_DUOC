package com.duoc.prestaaula.red

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class EquiposPracticaViewModel(
    private val repositorio: EquiposRemotosRepository = EquiposRemotosRepository()
) : ViewModel() {
    private var cargaLista: Job? = null
    private var cargaDetalle: Job? = null

    private val _lista = MutableStateFlow<EstadoRemoto<List<EquipoDto>>>(EstadoRemoto.Inicio)
    val lista = _lista.asStateFlow()

    private val _detalle = MutableStateFlow<EstadoRemoto<EquipoDto>>(EstadoRemoto.Inicio)
    val detalle = _detalle.asStateFlow()

    // Pantalla inicial y formulario Buscar pasan por este mismo método.
    private var ultimaBusqueda = "" to false

    fun reintentar() = buscar(ultimaBusqueda.first, ultimaBusqueda.second)

    fun cargarLista() = buscar("", false)

    fun buscar(texto: String, soloDisponibles: Boolean) {
        ultimaBusqueda = texto to soloDisponibles
        val consulta = texto.trim()
        cargaLista?.cancel()
        if (consulta.length > 80) {
            _lista.value = EstadoRemoto.Error("Escribe hasta 80 caracteres.")
            return
        }
        cargaLista = viewModelScope.launch {
            _lista.value = EstadoRemoto.Cargando
            _lista.value = resolverConsulta {
                repositorio.listar(consulta.ifBlank { null }, if (soloDisponibles) true else null)
            }
        }
    }

    // La pantalla de detalle recibe el ID seleccionado en Navigation Compose.
    fun abrirDetalle(id: Int) {
        cargaDetalle?.cancel()
        cargaDetalle = viewModelScope.launch {
            _detalle.value = EstadoRemoto.Cargando
            _detalle.value = resolverConsulta { repositorio.obtener(id) }
        }
    }
}


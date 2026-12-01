package com.duoc.prestaaula.ui.screens.equipment

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.duoc.prestaaula.red.*
import com.duoc.prestaaula.ui.components.AppTopBar

@Composable
fun CatalogoScreen(onBack: () -> Unit, onEquipo: (Int) -> Unit) {
    val vm: EquiposPracticaViewModel = viewModel()
    val estado by vm.lista.collectAsStateWithLifecycle()
    var texto by rememberSaveable { mutableStateOf("") }
    var disponibles by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(vm) {
        if (vm.lista.value == EstadoRemoto.Inicio) vm.cargarLista()
    }
    Scaffold(topBar = { AppTopBar("Catálogo EduForal", onBack) }) { padding ->
        LazyColumn(Modifier.fillMaxSize().padding(padding), contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                OutlinedTextField(texto, { texto = it }, label = { Text("Buscar equipo") },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(disponibles, { disponibles = it })
                    Text("Solo disponibles")
                }
                Button(onClick = { vm.buscar(texto, disponibles) }) { Text("Buscar") }
            }
            when (val resultado = estado) {
                is EstadoRemoto.Datos -> items(resultado.valor, key = { it.id }) { equipo ->
                    OutlinedButton(onClick = { onEquipo(equipo.id) }, modifier = Modifier.fillMaxWidth()) {
                        Text(equipo.nombre)
                    }
                }
                else -> item { EstadoConsulta(resultado, vm::reintentar) }
            }
        }
    }
}

@Composable
fun DetalleRemotoScreen(id: Int, onBack: () -> Unit) {
    val vm: EquiposPracticaViewModel = viewModel()
    val estado by vm.detalle.collectAsStateWithLifecycle()
    LaunchedEffect(id) { vm.abrirDetalle(id) }
    Scaffold(topBar = { AppTopBar("Detalle de equipo", onBack) }) { padding ->
        Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val resultado = estado) {
                is EstadoRemoto.Datos -> with(resultado.valor) {
                    Text(nombre, style = MaterialTheme.typography.titleLarge)
                    Text("ID EduForal: $id")
                    Text(ubicacion ?: "Ubicación por confirmar")
                    Text(if (disponible) "Disponible" else "No disponible")
                }
                else -> EstadoConsulta(resultado) { vm.abrirDetalle(id) }
            }
        }
    }
}

@Composable
private fun EstadoConsulta(estado: EstadoRemoto<*>, reintentar: () -> Unit) {
    when (estado) {
        EstadoRemoto.Inicio, EstadoRemoto.Cargando -> CircularProgressIndicator()
        EstadoRemoto.Vacio -> Text("Sin resultados")
        is EstadoRemoto.Error -> Column {
            Text(estado.mensaje)
            TextButton(onClick = reintentar) { Text("Reintentar") }
        }
        is EstadoRemoto.Datos -> Unit
    }
}

package com.duoc.prestaaula.red

import com.squareup.moshi.JsonDataException
import java.io.IOException
import retrofit2.HttpException

sealed interface EstadoRemoto<out T> {
    data object Inicio : EstadoRemoto<Nothing>
    data object Cargando : EstadoRemoto<Nothing>
    data object Vacio : EstadoRemoto<Nothing>
    data class Datos<T>(val valor: T) : EstadoRemoto<T>
    data class Error(val mensaje: String) : EstadoRemoto<Nothing>
}

suspend fun <T> resolverConsulta(operacion: suspend () -> T): EstadoRemoto<T> = try {
    val dato = operacion()
    if (dato is List<*> && dato.isEmpty()) EstadoRemoto.Vacio
    else EstadoRemoto.Datos(dato)
} catch (e: HttpException) {
    val mensaje = when (e.code()) {
        400 -> "Revisa el filtro ingresado."
        404 -> "El registro que buscas no está en el catálogo."
        else -> "El servicio devolvió HTTP ${e.code()}. Intenta volver a cargar."
    }
    EstadoRemoto.Error(mensaje)
} catch (e: JsonDataException) {
    EstadoRemoto.Error("La respuesta no tiene el formato que espera la app.")
} catch (e: IOException) {
    EstadoRemoto.Error("No se pudo leer la respuesta. Revisa la conexión e intenta de nuevo.")
}

package com.duoc.prestaaula.data.remote

import com.duoc.prestaaula.data.session.SessionManager
import com.duoc.prestaaula.domain.model.Outcome
import com.google.gson.JsonParseException
import com.google.gson.JsonParser
import java.io.IOException
import retrofit2.HttpException

internal const val LOGIN_REQUIRED = "Inicia sesión para continuar"

internal suspend fun <T> request(
    onUnauthorized: () -> Unit = {},
    call: suspend () -> T
): Outcome<T> = try {
    Outcome.Success(call())
} catch (error: HttpException) {
    if (error.code() == 401) onUnauthorized()
    val message = runCatching {
        error.response()?.errorBody()?.string()?.let {
            JsonParser.parseString(it).asJsonObject.get("message")?.asString
        }
    }.getOrNull()?.takeIf { it.isNotBlank() && it != "No message available" }
    val fallback = when (error.code()) {
        401 -> LOGIN_REQUIRED
        403 -> "Tu perfil no tiene permiso para esta acción"
        404 -> "El registro solicitado no existe"
        413 -> "La fotografía supera los 10 MB"
        in 400..499 -> "Revisa los datos ingresados"
        else -> "El servicio no está disponible. Intenta nuevamente"
    }
    Outcome.Failure(if (error.code() >= 500) fallback else message ?: fallback)
} catch (_: IOException) {
    Outcome.Failure("No se pudo conectar con el servicio. Revisa la conexión")
} catch (_: JsonParseException) {
    Outcome.Failure("El servicio entregó una respuesta inválida")
}

internal suspend fun <T> authenticated(
    session: SessionManager,
    credentials: AuthSession? = session.current.value,
    call: suspend (String) -> T
): Outcome<T> {
    if (credentials == null || credentials.token != session.current.value?.token) {
        return Outcome.Failure(LOGIN_REQUIRED)
    }
    return request(onUnauthorized = { session.logout(credentials.token) }) {
        call("Bearer ${credentials.token}")
    }
}

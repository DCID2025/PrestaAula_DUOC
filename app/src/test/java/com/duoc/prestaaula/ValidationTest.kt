package com.duoc.prestaaula

import com.duoc.prestaaula.domain.model.EquipmentTypes
import com.duoc.prestaaula.domain.model.TimeBlocks
import com.duoc.prestaaula.domain.model.WeekDays
import com.duoc.prestaaula.domain.validation.Validators
import com.duoc.prestaaula.util.DateUtils
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ValidationTest {
    @Test
    fun validaCredencialesYNombre() {
        assertNull(Validators.email("  nombre@colegio.cl "))
        listOf("", "nombre@colegio", "nombre colegio.cl", "x".repeat(250) + "@a.cl").forEach {
            assertNotNull(Validators.email(it))
        }
        assertNull(Validators.loginPassword("Clave123"))
        assertNotNull(Validators.loginPassword(" "))
        assertNull(Validators.newPassword("Clave123"))
        listOf("", "C1a", "minuscula123", "MAYUSCULA123", "SinNumero", "Á".repeat(37) + "a1").forEach {
            assertNotNull(Validators.newPassword(it))
        }
        assertNull(Validators.confirmPassword("Clave123", "Clave123"))
        assertNotNull(Validators.confirmPassword("Clave123", ""))
        assertNotNull(Validators.confirmPassword("Clave123", "Clave456"))
        assertNull(Validators.personName(" Ana María Pérez "))
        listOf("", "A", "Nombre 1", "Adonis", "A".repeat(121)).forEach { assertNotNull(Validators.personName(it)) }
    }

    @Test
    fun validaFormularioDeEquipo() {
        assertNull(Validators.equipmentType("Tablet"))
        assertNotNull(Validators.equipmentType(""))
        assertNull(Validators.brand(" HP "))
        listOf("", "H", "X".repeat(31)).forEach { assertNotNull(Validators.brand(it)) }
        assertNull(Validators.internalCode(" nb-001 "))
        assertNotNull(Validators.internalCode(""))
        assertNotNull(Validators.internalCode("NB001"))
        assertNull(Validators.equipmentNotes("x".repeat(120)))
        assertNotNull(Validators.equipmentNotes("x".repeat(121)))
    }

    @Test
    fun validaFechaCursoObservacionesFotoYDisponibilidad() {
        assertNull(Validators.course("5° Básico A"))
        listOf("", "A", "X".repeat(31)).forEach { assertNotNull(Validators.course(it)) }
        assertNotNull(Validators.reservationDate(999, 1000))
        assertNull(Validators.reservationDate(1000, 1000))
        assertNull(Validators.reservationDate(1060, 1000))
        assertNotNull(Validators.reservationDate(1061, 1000))
        assertNull(Validators.observations("", false))
        assertNotNull(Validators.observations("", true))
        assertNotNull(Validators.observations("Pantalla", true))
        assertNull(Validators.observations("Pantalla trizada", true))
        assertNotNull(Validators.observations("X".repeat(201), false))
        assertNull(Validators.photo(null, false))
        assertNotNull(Validators.photo(null, true))
        assertNotNull(Validators.photo(" ", true))
        assertNull(Validators.photo("foto.jpg", true))
        assertNotNull(Validators.availabilityRange(5, 4))
        assertNull(Validators.availabilityRange(5, 5))
        assertNull(Validators.availabilityRange(1, 8))
    }

    @Test
    fun usaBloquesDeClasesYFechasDeChile() {
        assertEquals((1..8).toList(), TimeBlocks.all.map { it.number })
        assertEquals("Bloque 2 (08:45 - 09:30)", TimeBlocks.label(2))
        assertEquals(TimeBlocks.all.first(), TimeBlocks.byNumber(9))
        assertEquals("Lunes", WeekDays.name(1))
        assertEquals("Día 6", WeekDays.name(6))
        assertEquals((1..5).toList(), WeekDays.numbers)
        assertTrue("Proyector" in EquipmentTypes.all)
        val day = LocalDate.of(2026, 12, 25).toEpochDay()
        assertEquals("25/12/2026", DateUtils.format(day))
        assertEquals(day, DateUtils.fromUtcMillis(DateUtils.toUtcMillis(day)))
        assertEquals(-1L, DateUtils.fromUtcMillis(-1L))
        assertEquals(
            "25/12/2026 09:00",
            DateUtils.formatMillis(Instant.parse("2026-12-25T12:00:00Z").toEpochMilli())
        )
        assertEquals(LocalDate.now(ZoneId.of("America/Santiago")).toEpochDay(), DateUtils.today())
    }
}

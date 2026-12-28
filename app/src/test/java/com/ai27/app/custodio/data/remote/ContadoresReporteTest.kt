package com.ai27.app.custodio.data.remote

import com.ai27.app.custodio.domain.model.Ciclo
import com.ai27.app.custodio.domain.model.EstadoSubida
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Qué escribe `actualizarContadores` (DEC-189). Debe cuadrar con `contadoresValidos` de
 * `pf-infra-firebase/firestore.rules`. La lógica vieja (`completo = local || previo`)
 * mandaba `completo = true` sobre reportes ACTIVO del servidor y la regla los rechazaba.
 */
class ContadoresReporteTest {

    @Test
    fun `ACTIVO en el servidor con local completo escribe completo false`() {
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.ACTIVO,
            subidaPrevia = EstadoSubida.EN_PROGRESO,
            mediosSubidosPrevios = 2,
            mediosEsperadosServidor = null,
            estadoLocal = EstadoSubida.COMPLETA,
            mediosSubidosLocal = 3,
        )

        assertEquals(ContadoresReporte(EstadoSubida.COMPLETA, 3, completo = false), contadores)
    }

    @Test
    fun `CERRADO con subidos igual a esperados escribe completo true`() {
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.CERRADO,
            subidaPrevia = EstadoSubida.EN_PROGRESO,
            mediosSubidosPrevios = 2,
            mediosEsperadosServidor = 3,
            estadoLocal = EstadoSubida.COMPLETA,
            mediosSubidosLocal = 3,
        )

        assertEquals(ContadoresReporte(EstadoSubida.COMPLETA, 3, completo = true), contadores)
    }

    @Test
    fun `CERRADO incompleto escribe completo false`() {
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.CERRADO,
            subidaPrevia = EstadoSubida.PENDIENTE,
            mediosSubidosPrevios = 1,
            mediosEsperadosServidor = 3,
            estadoLocal = EstadoSubida.EN_PROGRESO,
            mediosSubidosLocal = 2,
        )

        assertEquals(ContadoresReporte(EstadoSubida.EN_PROGRESO, 2, completo = false), contadores)
    }

    @Test
    fun `CERRADO sin esperados en el servidor escribe completo false`() {
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.CERRADO,
            subidaPrevia = null,
            mediosSubidosPrevios = 0,
            mediosEsperadosServidor = null,
            estadoLocal = EstadoSubida.COMPLETA,
            mediosSubidosLocal = 2,
        )

        assertEquals(ContadoresReporte(EstadoSubida.COMPLETA, 2, completo = false), contadores)
    }

    @Test
    fun `mediosSubidos no pasa de los esperados del servidor`() {
        // Local cuenta 5 (p. ej. medios capturados después del cierre); el servidor espera 3.
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.CERRADO,
            subidaPrevia = EstadoSubida.EN_PROGRESO,
            mediosSubidosPrevios = 2,
            mediosEsperadosServidor = 3,
            estadoLocal = EstadoSubida.COMPLETA,
            mediosSubidosLocal = 5,
        )

        assertEquals(ContadoresReporte(EstadoSubida.COMPLETA, 3, completo = true), contadores)
    }

    @Test
    fun `mediosSubidos y subida no retroceden ante una escritura vieja`() {
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.CERRADO,
            subidaPrevia = EstadoSubida.COMPLETA,
            mediosSubidosPrevios = 3,
            mediosEsperadosServidor = 3,
            estadoLocal = EstadoSubida.PENDIENTE,
            mediosSubidosLocal = 1,
        )

        assertEquals(ContadoresReporte(EstadoSubida.COMPLETA, 3, completo = true), contadores)
    }

    @Test
    fun `un previo por encima de esperados se conserva y no es completo`() {
        // Estado que las reglas no deberían dejar existir. Si existe, bajar el contador
        // violaría la monotonía de la regla; se conserva el previo y completo queda false.
        val contadores = contadoresAEscribir(
            cicloServidor = Ciclo.CERRADO,
            subidaPrevia = EstadoSubida.EN_PROGRESO,
            mediosSubidosPrevios = 4,
            mediosEsperadosServidor = 3,
            estadoLocal = EstadoSubida.COMPLETA,
            mediosSubidosLocal = 3,
        )

        assertEquals(ContadoresReporte(EstadoSubida.COMPLETA, 4, completo = false), contadores)
    }
}

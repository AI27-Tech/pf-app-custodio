package com.ai27.app.custodio.data.remote

import com.ai27.app.custodio.domain.model.Ciclo
import com.ai27.app.custodio.domain.model.EstadoSubida

/** Los tres campos que `actualizarContadores` escribe en `reportes/{id}`. */
internal data class ContadoresReporte(
    val subida: EstadoSubida,
    val mediosSubidos: Int,
    val completo: Boolean,
)

/**
 * Decide qué contadores escribir a partir de lo que el servidor YA tiene y de lo local.
 *
 * Debe cuadrar con `contadoresValidos` de `pf-infra-firebase/firestore.rules`: con
 * `mediosEsperados` nulo, `completo` es false; con esperados conocido,
 * `completo == (mediosSubidos == mediosEsperados)`, `mediosSubidos <= mediosEsperados` y
 * `mediosSubidos` no retrocede. Antes `completo` era `local || previo` con datos locales y
 * mandaba `completo = true` sobre reportes que en el servidor seguían ACTIVO con esperados
 * nulo: ~170k–250k escrituras rechazadas al día (DEC-189).
 *
 * El `completo` local no entra: el servidor es quien sabe si ya hay esperados y ciclo
 * cerrado, así que aquí se recalcula. `subida` solo avanza de rango, como antes.
 */
internal fun contadoresAEscribir(
    cicloServidor: Ciclo?,
    subidaPrevia: EstadoSubida?,
    mediosSubidosPrevios: Int,
    mediosEsperadosServidor: Int?,
    estadoLocal: EstadoSubida,
    mediosSubidosLocal: Int,
): ContadoresReporte {
    val maximo = maxOf(mediosSubidosLocal, mediosSubidosPrevios)
    val acotado = mediosEsperadosServidor?.let { minOf(maximo, it) } ?: maximo
    // La monotonía manda sobre el tope: un previo ya por encima de esperados no se baja.
    val mediosSubidos = maxOf(acotado, mediosSubidosPrevios)
    // ACTIVO siempre tiene esperados nulo (se fijan al cerrar); el ciclo es una segunda guarda.
    val completo = mediosEsperadosServidor != null &&
        cicloServidor != Ciclo.ACTIVO &&
        mediosSubidos == mediosEsperadosServidor
    return ContadoresReporte(
        subida = maxRango(subidaPrevia, estadoLocal),
        mediosSubidos = mediosSubidos,
        completo = completo,
    )
}

/** Orden de avance del rango de `subida`: una vez COMPLETA, nunca se retrocede. */
private fun rangoSubida(estado: EstadoSubida): Int = when (estado) {
    EstadoSubida.PENDIENTE -> 0
    EstadoSubida.EN_PROGRESO -> 1
    EstadoSubida.FALLIDA -> 2
    EstadoSubida.COMPLETA -> 3
}

private fun maxRango(anterior: EstadoSubida?, nuevo: EstadoSubida): EstadoSubida =
    if (anterior != null && rangoSubida(anterior) > rangoSubida(nuevo)) anterior else nuevo

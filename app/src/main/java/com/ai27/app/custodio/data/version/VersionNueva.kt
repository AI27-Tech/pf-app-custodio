package com.ai27.app.custodio.data.version

/**
 * Dice si hay una versión de Echo publicada más nueva que la instalada (DEC-189).
 *
 * La app se distribuye como APK sin tienda y no hay forma de forzar la actualización; solo
 * se avisa. La interfaz existe para que [com.ai27.app.custodio.ui.navigation.RootViewModel]
 * no dependa de Android ni de la red en sus pruebas.
 */
interface VersionNueva {
    /** El tag publicado (p. ej. `v1.0.5`) si es mayor que el instalado; `null` si no o si falla. */
    suspend fun buscar(): String?
}

/**
 * `true` solo si [publicada] es mayor que [instalada], comparando componente a componente
 * como números (`v1.0.10` > `v1.0.9`). Acepta el prefijo `v`. Si alguna no es de la forma
 * `N.N.N` (sufijos, texto, vacío), no avisa.
 */
internal fun esVersionMayor(publicada: String, instalada: String): Boolean {
    val a = componentes(publicada) ?: return false
    val b = componentes(instalada) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

private fun componentes(version: String): List<Int>? =
    version.trim().removePrefix("v").split('.').map { parte ->
        parte.toIntOrNull()?.takeIf { it >= 0 } ?: return null
    }

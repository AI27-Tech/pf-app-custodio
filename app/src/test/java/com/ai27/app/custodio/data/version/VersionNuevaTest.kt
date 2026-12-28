package com.ai27.app.custodio.data.version

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Comparación de versiones del aviso de versión nueva (DEC-189). */
class VersionNuevaTest {

    @Test
    fun `una version publicada mayor avisa`() {
        assertTrue(esVersionMayor("v1.0.5", "1.0.4"))
        assertTrue(esVersionMayor("v1.1.0", "1.0.9"))
        assertTrue(esVersionMayor("v2.0.0", "1.9.9"))
    }

    @Test
    fun `se compara por numero y no por texto`() {
        assertTrue(esVersionMayor("v1.0.10", "1.0.9"))
        assertFalse(esVersionMayor("v1.0.9", "1.0.10"))
    }

    @Test
    fun `la misma version no avisa con o sin prefijo v`() {
        assertFalse(esVersionMayor("v1.0.5", "1.0.5"))
        assertFalse(esVersionMayor("1.0.5", "v1.0.5"))
        assertFalse(esVersionMayor("v1.0", "1.0.0"))
    }

    @Test
    fun `una version publicada menor no avisa`() {
        assertFalse(esVersionMayor("v1.0.4", "1.0.5"))
    }

    @Test
    fun `valores invalidos no avisan`() {
        assertFalse(esVersionMayor("", "1.0.4"))
        assertFalse(esVersionMayor("latest", "1.0.4"))
        assertFalse(esVersionMayor("v1.0.5-rc1", "1.0.4"))
        assertFalse(esVersionMayor("v1..5", "1.0.4"))
        assertFalse(esVersionMayor("v-2.0.0", "1.0.4"))
        assertFalse(esVersionMayor("v1.0.5", "1.0.4-debug"))
    }
}

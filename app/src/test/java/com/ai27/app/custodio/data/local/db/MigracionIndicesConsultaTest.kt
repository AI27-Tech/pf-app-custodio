package com.ai27.app.custodio.data.local.db

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Migración 6→7: los índices de las consultas calientes de Room deben existir tanto al migrar una
 * base v6 real como al crear una instalación nueva. Se abre siempre con [EchoDatabase.crearBaseDatos]
 * para ejercer también la validación de Room y la recreación del índice único parcial en `onOpen`.
 */
class MigracionIndicesConsultaTest {

    private lateinit var archivoDb: File

    private val indicesEsperados = linkedMapOf(
        "index_medios_reporteId_createdAtDevice" to listOf("reporteId", "createdAtDevice"),
        "index_medios_reporteId_estadoSubida_tieneSituacion" to
            listOf("reporteId", "estadoSubida", "tieneSituacion"),
        "index_reportes_custodioUid_ciclo_fechaLocal" to
            listOf("custodioUid", "ciclo", "fechaLocal"),
        "index_reportes_custodioUid_fechaLocal" to listOf("custodioUid", "fechaLocal"),
    )

    private val ddlReportesV6 = """
        CREATE TABLE `reportes` (`id` TEXT NOT NULL, `placas` TEXT NOT NULL,
        `placasCapturadas` TEXT NOT NULL, `custodioUid` TEXT NOT NULL,
        `custodioCorreo` TEXT NOT NULL, `clienteId` TEXT NOT NULL, `deviceId` TEXT NOT NULL,
        `fechaLocal` TEXT NOT NULL, `createdAtDevice` INTEGER NOT NULL, `ciclo` TEXT NOT NULL,
        `subida` TEXT NOT NULL, `completo` INTEGER NOT NULL, `mediosEsperados` INTEGER,
        `mediosSubidos` INTEGER NOT NULL, `fotos` INTEGER NOT NULL, `audios` INTEGER NOT NULL,
        `durationMsTotal` INTEGER NOT NULL, `schemaVersion` INTEGER NOT NULL, `closedAt` INTEGER,
        `comentario` TEXT, `hayNovedad` INTEGER NOT NULL, `motivoDescarte` TEXT,
        PRIMARY KEY(`id`))
    """.trimIndent()

    private val ddlMediosV6 = """
        CREATE TABLE `medios` (`id` TEXT NOT NULL, `reporteId` TEXT NOT NULL, `tipo` TEXT NOT NULL,
        `origen` TEXT NOT NULL, `createdAtDevice` INTEGER NOT NULL, `contentType` TEXT NOT NULL,
        `estadoSubida` TEXT NOT NULL, `etiquetas` TEXT NOT NULL, `tieneSituacion` INTEGER NOT NULL,
        `localPath` TEXT, `storagePath` TEXT, `thumbnailPath` TEXT, `gpsLat` REAL, `gpsLng` REAL,
        `gpsAccuracyM` REAL, `gpsAgeMs` INTEGER, `ubicacionTexto` TEXT, `comentario` TEXT,
        `sizeBytes` INTEGER, `durationMs` INTEGER, `sha256` TEXT, `ultimoError` TEXT,
        `intentosSubida` INTEGER NOT NULL, `revelada` INTEGER NOT NULL DEFAULT 1,
        `rotacionGrados` INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(`id`))
    """.trimIndent()

    private fun crearBaseV6() {
        archivoDb = File.createTempFile("migracion-indices-", ".db").also { it.delete() }
        val connection = BundledSQLiteDriver().open(archivoDb.absolutePath)
        connection.execSQL(ddlReportesV6)
        connection.execSQL(ddlMediosV6)
        // El índice parcial manual que una instalación v6 real conserva en disco.
        connection.execSQL(EchoDatabase.INDICE_UNICO_ACTIVO)
        connection.execSQL(
            "INSERT INTO reportes (id, placas, placasCapturadas, custodioUid, custodioCorreo, " +
                "clienteId, deviceId, fechaLocal, createdAtDevice, ciclo, subida, completo, " +
                "mediosEsperados, mediosSubidos, fotos, audios, durationMsTotal, schemaVersion, hayNovedad) " +
                "VALUES ('r-1','736-DBK','736-DBK','u-1','custodio@ai27.com','cl-1','d-1'," +
                "'2026-11-06',0,'CERRADO','COMPLETA',1,0,0,0,0,0,1,0)",
        )
        connection.execSQL(
            "INSERT INTO medios (id, reporteId, tipo, origen, createdAtDevice, contentType, " +
                "estadoSubida, etiquetas, tieneSituacion, intentosSubida) " +
                "VALUES ('m-1','r-1','FOTO','CAMARA',0,'image/jpeg','COMPLETA','[]',0,0)",
        )
        connection.execSQL("PRAGMA user_version = 6")
        connection.close()
    }

    @After
    fun limpiar() {
        if (::archivoDb.isInitialized) archivoDb.delete()
    }

    private fun version(): Long =
        BundledSQLiteDriver().open(archivoDb.absolutePath).use { connection ->
            connection.prepare("PRAGMA user_version").use { st ->
                check(st.step())
                st.getLong(0)
            }
        }

    private fun columnasDeIndice(nombre: String): List<String> =
        BundledSQLiteDriver().open(archivoDb.absolutePath).use { connection ->
            connection.prepare("PRAGMA index_info('$nombre')").use { st ->
                buildList {
                    while (st.step()) add(st.getText(2))
                }
            }
        }

    private fun existeIndice(nombre: String): Boolean =
        BundledSQLiteDriver().open(archivoDb.absolutePath).use { connection ->
            connection.prepare(
                "SELECT COUNT(*) FROM sqlite_master WHERE type = 'index' AND name = '$nombre'",
            ).use { st ->
                st.step()
                st.getLong(0) == 1L
            }
        }

    private fun planDe(sql: String): String =
        BundledSQLiteDriver().open(archivoDb.absolutePath).use { connection ->
            connection.prepare("EXPLAIN QUERY PLAN $sql").use { st ->
                buildList {
                    while (st.step()) add(st.getText(3))
                }.joinToString("\n")
            }
        }

    private fun verificarIndices() {
        indicesEsperados.forEach { (nombre, columnas) ->
            assertEquals(nombre, columnas, columnasDeIndice(nombre))
        }
    }

    @Test
    fun `una base v6 migra a v7 con los indices de consulta y conserva los datos`() = runBlocking {
        crearBaseV6()

        val db = EchoDatabase.crearBaseDatos(archivoDb.absolutePath)
        try {
            val reporte = db.reporteDao().obtenerPorId("r-1")
            assertNotNull("La migración debe conservar el reporte", reporte)
            assertEquals("u-1", reporte!!.custodioUid)

            val medio = db.medioDao().obtenerPorId("m-1")
            assertNotNull("La migración debe conservar el medio", medio)
            assertEquals("r-1", medio!!.reporteId)
        } finally {
            db.close()
        }

        assertEquals(7L, version())
        verificarIndices()
        assertTrue(
            "onOpen debe recrear el índice único parcial",
            existeIndice("ux_reportes_activo_por_custodio"),
        )
    }

    @Test
    fun `una base nueva nace en v7 con los mismos indices`() = runBlocking {
        archivoDb = File.createTempFile("indices-nuevos-", ".db").also { it.delete() }

        val db = EchoDatabase.crearBaseDatos(archivoDb.absolutePath)
        try {
            db.reporteDao().obtenerPorId("sin-datos")
        } finally {
            db.close()
        }

        assertEquals(7L, version())
        verificarIndices()
        assertTrue(existeIndice("ux_reportes_activo_por_custodio"))
    }

    @Test
    fun `los indices sirven para las consultas del DAO`() = runBlocking {
        crearBaseV6()
        val db = EchoDatabase.crearBaseDatos(archivoDb.absolutePath)
        try {
            db.reporteDao().obtenerPorId("r-1")
        } finally {
            db.close()
        }

        val consultas = mapOf(
            "index_medios_reporteId_createdAtDevice" to
                "SELECT * FROM medios INDEXED BY index_medios_reporteId_createdAtDevice " +
                "WHERE reporteId = 'r-1' ORDER BY createdAtDevice ASC",
            "index_medios_reporteId_estadoSubida_tieneSituacion" to
                "SELECT COUNT(*) FROM medios m " +
                "INDEXED BY index_medios_reporteId_estadoSubida_tieneSituacion " +
                "INNER JOIN reportes r ON m.reporteId = r.id " +
                "WHERE r.custodioUid = 'u-1' AND m.estadoSubida != 'COMPLETA'",
            "index_reportes_custodioUid_ciclo_fechaLocal" to
                "SELECT * FROM reportes INDEXED BY index_reportes_custodioUid_ciclo_fechaLocal " +
                "WHERE custodioUid = 'u-1' AND ciclo IN ('CERRADO','DESCARTADO') " +
                "AND fechaLocal >= '2026-11-01' ORDER BY createdAtDevice DESC",
            "index_reportes_custodioUid_fechaLocal" to
                "SELECT * FROM reportes INDEXED BY index_reportes_custodioUid_fechaLocal " +
                "WHERE custodioUid = 'u-1' AND fechaLocal >= '2026-11-01' " +
                "AND (subida != 'COMPLETA' OR (mediosEsperados IS NOT NULL AND completo = 0)) " +
                "ORDER BY createdAtDevice ASC",
        )

        consultas.forEach { (indice, sql) ->
            val plan = planDe(sql)
            assertTrue(
                "$indice debe atender su consulta:\n$plan",
                indice in plan && ("USING INDEX" in plan || "USING COVERING INDEX" in plan),
            )
        }
    }
}
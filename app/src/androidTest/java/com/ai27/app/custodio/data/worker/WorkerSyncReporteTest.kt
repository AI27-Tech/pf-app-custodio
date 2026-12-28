package com.ai27.app.custodio.data.worker

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import com.ai27.app.custodio.data.diagnostico.RegistroDeFallos
import com.ai27.app.custodio.data.local.archivo.FilesDirAlmacenArchivos
import com.ai27.app.custodio.data.local.db.EchoDatabase
import com.ai27.app.custodio.data.pipeline.ReporteSyncProceso
import com.ai27.app.custodio.data.remote.ReporteRemoto
import com.ai27.app.custodio.data.repository.RoomMedioRepository
import com.ai27.app.custodio.data.repository.RoomReporteRepository
import com.ai27.app.custodio.domain.Result
import com.ai27.app.custodio.domain.error.DominioError
import com.ai27.app.custodio.domain.model.Ciclo
import com.ai27.app.custodio.domain.model.EstadoSubida
import com.ai27.app.custodio.domain.model.Reporte
import com.ai27.app.custodio.domain.model.ResumenMedios
import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Decisión de reintentos de [WorkerSyncReporte] (DEC-189): lo permanente falla de inmediato
 * y se reporta; lo transitorio se reintenta hasta [WorkerSyncReporte.MAX_INTENTOS].
 */
@RunWith(AndroidJUnit4::class)
class WorkerSyncReporteTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var database: EchoDatabase
    private lateinit var archivoDb: File
    private lateinit var directorioMedios: File
    private lateinit var reportes: RoomReporteRepository
    private lateinit var medios: RoomMedioRepository
    private val registroDeFallos = RegistroFake()

    /** Remoto que falla siempre con el mismo error. */
    private class RemotoQueFalla(private val error: DominioError) : ReporteRemoto {
        override suspend fun obtenerCiclo(reporteId: String): Result<Ciclo?> = Result.Failure(error)
        override suspend fun crear(reporte: Reporte): Result<Unit> = Result.Failure(error)
        override suspend fun cerrar(reporte: Reporte): Result<Unit> = Result.Failure(error)
        override suspend fun descartar(reporte: Reporte): Result<Unit> = Result.Failure(error)
        override suspend fun actualizarContadores(
            reporteId: String,
            estado: EstadoSubida,
            mediosSubidos: Int,
            completo: Boolean,
        ): Result<Unit> = Result.Failure(error)
    }

    private class RegistroFake : RegistroDeFallos {
        val contextos: MutableList<String> = mutableListOf()
        override fun registrar(contexto: String, causa: Throwable) {
            contextos += contexto
        }
    }

    @Before
    fun preparar() {
        archivoDb = File(context.cacheDir, "sync-${UUID.randomUUID()}.db")
        database = EchoDatabase.crearBaseDatos(archivoDb.absolutePath)
        directorioMedios = File(context.cacheDir, "sync-medios-${UUID.randomUUID()}").also { it.mkdirs() }
        reportes = RoomReporteRepository(database)
        medios = RoomMedioRepository(database, FilesDirAlmacenArchivos(directorioMedios), EtiquetasFijas())
    }

    @After
    fun limpiar() {
        database.close()
        archivoDb.delete()
        directorioMedios.deleteRecursively()
    }

    private suspend fun sembrarReporte(): String {
        val reporte = Reporte(
            id = "reporte-${UUID.randomUUID()}",
            placas = "ABC123",
            placasCapturadas = "abc-123",
            custodioUid = "custodio-1",
            custodioCorreo = "custodio@ai27.test",
            clienteId = "cliente-provisional",
            deviceId = "dispositivo-1",
            fechaLocal = "2026-12-28",
            createdAtDevice = Instant.parse("2026-12-28T15:00:00Z"),
            ciclo = Ciclo.ACTIVO,
            subida = EstadoSubida.PENDIENTE,
            completo = false,
            mediosEsperados = null,
            mediosSubidos = 0,
            resumenMedios = ResumenMedios(),
        )
        assertTrue(reportes.crear(reporte) is Result.Success)
        return reporte.id
    }

    private fun worker(remoto: ReporteRemoto, reporteId: String, intento: Int): WorkerSyncReporte {
        val proceso = ReporteSyncProceso(reportes, medios, remoto)
        val factory = object : WorkerFactory() {
            override fun createWorker(
                appContext: Context,
                workerClassName: String,
                workerParameters: WorkerParameters,
            ): ListenableWorker = WorkerSyncReporte(appContext, workerParameters, proceso, registroDeFallos)
        }
        return TestListenableWorkerBuilder<WorkerSyncReporte>(
            context = context,
            inputData = workDataOf(SubidaScheduler.REPORTE_ID to reporteId),
        )
            .setRunAttemptCount(intento)
            .setWorkerFactory(factory)
            .build()
    }

    @Test
    fun un_permiso_denegado_falla_en_el_primer_intento_y_se_reporta() = runBlocking {
        val reporteId = sembrarReporte()

        val resultado = worker(RemotoQueFalla(DominioError.PermisoDenegado), reporteId, intento = 0).doWork()

        assertEquals(ListenableWorker.Result.failure(), resultado)
        assertEquals(listOf("sync_reporte_permanente"), registroDeFallos.contextos)
    }

    @Test
    fun un_fallo_transitorio_reintenta_hasta_el_tope() = runBlocking {
        val reporteId = sembrarReporte()
        val remoto = RemotoQueFalla(DominioError.SinConexion)

        for (intento in 0 until WorkerSyncReporte.MAX_INTENTOS) {
            assertEquals(ListenableWorker.Result.retry(), worker(remoto, reporteId, intento).doWork())
        }
        assertEquals(
            ListenableWorker.Result.failure(),
            worker(remoto, reporteId, WorkerSyncReporte.MAX_INTENTOS).doWork(),
        )
        assertTrue("Lo transitorio no se reporta como permanente", registroDeFallos.contextos.isEmpty())
    }
}

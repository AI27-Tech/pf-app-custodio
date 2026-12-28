package com.ai27.app.custodio.data.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.ai27.app.custodio.data.diagnostico.RegistroDeFallos
import com.ai27.app.custodio.data.pipeline.ReporteSyncProceso
import com.ai27.app.custodio.data.remote.aTextoPersistible
import com.ai27.app.custodio.data.remote.esReintentable
import com.ai27.app.custodio.domain.Result as DominioResult
import com.ai27.app.custodio.domain.error.DominioError

// Asegura que el documento del reporte exista en Firestore y aplica su transición
// de ciclo y contadores según el estado local. Idempotente.
// Lo transitorio se reintenta hasta MAX_INTENTOS; lo permanente (p. ej. PermisoDenegado
// de las reglas) falla de inmediato y se reporta, como WorkerSubidaMedio (DEC-189).
class WorkerSyncReporte(
    appContext: Context,
    params: WorkerParameters,
    private val proceso: ReporteSyncProceso,
    private val registroDeFallos: RegistroDeFallos,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val reporteId = inputData.getString(SubidaScheduler.REPORTE_ID)
            ?: return Result.failure()

        return when (val resultado = proceso.ejecutar(reporteId)) {
            is DominioResult.Success -> Result.success()
            is DominioResult.Failure -> {
                val error = resultado.error
                when {
                    !esReintentable(error) -> {
                        registroDeFallos.registrar("sync_reporte_permanente", causaDe(error))
                        Result.failure()
                    }
                    runAttemptCount >= MAX_INTENTOS -> Result.failure()
                    else -> Result.retry()
                }
            }
        }
    }

    private fun causaDe(error: DominioError): Throwable = when (error) {
        is DominioError.Inesperado -> error.causa
        else -> IllegalStateException(error.aTextoPersistible())
    }

    companion object {
        const val MAX_INTENTOS = 4
    }
}

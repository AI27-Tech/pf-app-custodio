package com.ai27.app.custodio.data.version

import android.content.Context
import com.ai27.app.custodio.BuildConfig
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Lee el último release público de GitHub (sin token) como mucho una vez al día y guarda el
 * tag en preferencias, para que el aviso siga saliendo en los arranques del mismo día.
 * Cualquier fallo (sin red, 403 por límite de GitHub, JSON raro) se ignora: no hay aviso.
 * Un intento fallido no cuenta como chequeo del día; el siguiente arranque lo reintenta.
 */
class VersionNuevaGitHub @Inject constructor(
    @ApplicationContext context: Context,
) : VersionNueva {

    private val prefs = context.getSharedPreferences(NOMBRE_PREFS, Context.MODE_PRIVATE)

    override suspend fun buscar(): String? = withContext(Dispatchers.IO) {
        val hoy = LocalDate.now().toString()
        val tag = if (prefs.getString(CLAVE_FECHA, null) == hoy) {
            prefs.getString(CLAVE_TAG, null)
        } else {
            runCatching(::leerTagPublicado).getOrNull()?.also {
                prefs.edit().putString(CLAVE_FECHA, hoy).putString(CLAVE_TAG, it).apply()
            }
        }
        tag?.takeIf { esVersionMayor(it, BuildConfig.VERSION_NAME) }
    }

    private fun leerTagPublicado(): String? {
        val conexion = URL(URL_ULTIMO_RELEASE).openConnection() as HttpURLConnection
        return try {
            conexion.connectTimeout = TIMEOUT_MS
            conexion.readTimeout = TIMEOUT_MS
            conexion.setRequestProperty("Accept", "application/vnd.github+json")
            conexion.setRequestProperty("User-Agent", "Echo/${BuildConfig.VERSION_NAME}")
            if (conexion.responseCode != HttpURLConnection.HTTP_OK) return null
            val cuerpo = conexion.inputStream.bufferedReader().use { it.readText() }
            JSONObject(cuerpo).optString("tag_name").takeIf { it.isNotBlank() }
        } finally {
            conexion.disconnect()
        }
    }

    private companion object {
        const val URL_ULTIMO_RELEASE =
            "https://api.github.com/repos/AI27-Tech/pf-app-custodio/releases/latest"
        const val TIMEOUT_MS = 5_000
        const val NOMBRE_PREFS = "preferencias"
        const val CLAVE_FECHA = "version_nueva_fecha_chequeo"
        const val CLAVE_TAG = "version_nueva_tag"
    }
}

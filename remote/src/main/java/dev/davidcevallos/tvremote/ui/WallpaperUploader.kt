package dev.davidcevallos.tvremote.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONObject
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.URL
import java.net.URLEncoder

/**
 * Cliente HTTP local para subir fondos desde TV Remote al servidor embebido del launcher (POST /api/upload).
 * Valida estrictamente que la IP del TV pertenezca a red local privada (RFC 1918) antes de enviar.
 */
object WallpaperUploader {

    const val DEFAULT_PORT = 8765

    sealed class UploadResult {
        data class Ok(val name: String) : UploadResult()
        data class Error(val message: String) : UploadResult()
    }

    /** Sube el contenido de [uri] en streaming con reporte de porcentaje [onProgress] (0..100). */
    fun upload(
        context: Context,
        host: String,
        port: Int,
        pin: String,
        uri: Uri,
        applyNow: Boolean = true,
        onProgress: (Int) -> Unit,
    ): UploadResult {
        if (!isPrivateLanHost(host)) {
            return UploadResult.Error("Bloqueado por seguridad: solo se permite subir a una IP de red local.")
        }
        val (name, size) = queryMeta(context, uri)
        if (size <= 0L) {
            return UploadResult.Error("No se pudo determinar el tamaño del archivo seleccionado.")
        }
        var conn: HttpURLConnection? = null
        return try {
            val url = URL("http://$host:$port/api/upload")
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 8_000
                readTimeout = 30_000
                setFixedLengthStreamingMode(size)
                setRequestProperty("X-Auth-Token", pin.trim())
                setRequestProperty("X-Filename", URLEncoder.encode(name, "UTF-8"))
                setRequestProperty("X-Apply", if (applyNow) "true" else "false")
                setRequestProperty("Content-Type", "application/octet-stream")
            }

            context.contentResolver.openInputStream(uri)?.use { raw ->
                val input = BufferedInputStream(raw, 16 * 1024)
                conn.outputStream.use { out ->
                    val buf = ByteArray(16 * 1024)
                    var sent = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        sent += n
                        val pct = ((sent * 100) / size).toInt().coerceIn(0, 100)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                    out.flush()
                }
            } ?: return UploadResult.Error("No se pudo leer el archivo seleccionado.")

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (code in 200..299) {
                UploadResult.Ok(json?.optString("name").orEmpty().ifBlank { name })
            } else {
                UploadResult.Error(json?.optString("error").orEmpty().ifBlank { "Error del TV (HTTP $code)" })
            }
        } catch (e: Exception) {
            UploadResult.Error("No se pudo conectar al servidor de fondos del TV (${e.message ?: "abre Fondos → Subir fondo en el TV"})")
        } finally {
            conn?.disconnect()
        }
    }

    /** Verifica que [host] resuelva a una IPv4 privada RFC 1918 o link-local. */
    fun isPrivateLanHost(host: String): Boolean = runCatching {
        val addr = InetAddress.getByName(host)
        if (addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isLoopbackAddress) return@runCatching true
        if (addr is Inet4Address) {
            val b = addr.address
            val b0 = b[0].toInt() and 0xFF
            val b1 = b[1].toInt() and 0xFF
            b0 == 10 || (b0 == 172 && b1 in 16..31) || (b0 == 192 && b1 == 168)
        } else {
            false
        }
    }.getOrDefault(false)

    private fun queryMeta(context: Context, uri: Uri): Pair<String, Long> {
        var name = "fondo"
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    c.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                    size = c.getLong(1)
                }
            }
        }
        if (size <= 0L) {
            runCatching {
                context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { fd ->
                    if (fd.length > 0) size = fd.length
                }
            }
        }
        return name to size
    }
}

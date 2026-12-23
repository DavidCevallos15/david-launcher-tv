package dev.davidcevallos.launchertv

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Almacena dispositivos web autorizados (iPhone / navegador) para el Control Web PWA.
 * Guarda únicamente el hash SHA-256 de cada token de 256 bits (nunca en texto plano) y permite revocarlos todos.
 */
class WebRemoteTokenStore(context: Context) {

    private val prefs = LauncherPrefs(context.applicationContext)
    private val rng = SecureRandom()

    /** Emite un token persistente nuevo para un dispositivo que validó el PIN en pantalla. */
    @Synchronized
    fun issueToken(deviceLabel: String): String {
        val raw = ByteArray(32).also { rng.nextBytes(it) }
        val token = raw.joinToString("") { "%02x".format(it) }
        val hash = sha256(token)
        val arr = loadArray()
        arr.put(
            JSONObject()
                .put("hash", hash)
                .put("label", deviceLabel.trim().take(32).ifBlank { "Navegador" })
                .put("at", System.currentTimeMillis()),
        )
        // Limitar a los últimos 10 dispositivos emparejados
        while (arr.length() > 10) arr.remove(0)
        prefs.webRemoteTokensJson = arr.toString()
        return token
    }

    /** Valida un token de dispositivo en tiempo constante contra los hashes guardados. */
    @Synchronized
    fun isValid(token: String): Boolean {
        if (token.length < 32) return false
        val actual = sha256(token).toByteArray(Charsets.US_ASCII)
        val arr = loadArray()
        for (i in 0 until arr.length()) {
            val expected = arr.optJSONObject(i)?.optString("hash", "")?.toByteArray(Charsets.US_ASCII) ?: continue
            if (expected.size == actual.size && MessageDigest.isEqual(expected, actual)) return true
        }
        return false
    }

    @Synchronized
    fun deviceCount(): Int = loadArray().length()

    /** Desvincula solo el dispositivo dueño de [token]. */
    @Synchronized
    fun revoke(token: String) {
        val hash = sha256(token)
        val arr = loadArray()
        for (i in arr.length() - 1 downTo 0) {
            if (arr.optJSONObject(i)?.optString("hash") == hash) arr.remove(i)
        }
        prefs.webRemoteTokensJson = arr.toString()
    }

    @Synchronized
    fun revokeAll() {
        prefs.webRemoteTokensJson = null
    }

    private fun loadArray(): JSONArray =
        runCatching { JSONArray(prefs.webRemoteTokensJson ?: "[]") }.getOrElse { JSONArray() }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

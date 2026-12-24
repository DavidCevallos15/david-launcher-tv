package dev.davidcevallos.tvremote.ui

import android.content.Context
import dev.davidcevallos.tvremote.core.AdbLink
import dev.davidcevallos.tvremote.core.SoftwareIdentity
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Instala David Launcher TV en el televisor desde el celular, sin computador: descarga la última versión
 * oficial y se la pasa por ADB de red. Deja concedidos los permisos del control y el launcher como inicio.
 *
 * shortcut: solo ADB clásico (puerto 5555); los TV que solo ofrecen "Depuración inalámbrica" con código
 * de emparejamiento necesitan el protocolo TLS/SPAKE2, y para ellos queda Downloader.
 */
object TvInstaller {

    private const val APK_URL =
        "https://github.com/DavidCevallos15/david-launcher-tv/releases/latest/download/david-launcher-tv.apk"
    private const val PKG = "dev.davidcevallos.launchertv"

    /** Bloqueante. Lanza una [IOException] con un mensaje para mostrar si algo falla. */
    fun install(context: Context, host: String, identity: SoftwareIdentity, onStep: (String) -> Unit) {
        if (!WallpaperUploader.isPrivateLanHost(host)) throw IOException("Escribe la IP de tu TV en esta misma red Wi-Fi.")
        onStep("Conectando con el TV…")
        var asked = false
        val tv = try {
            AdbLink.open(host, AdbLink.PORT, identity.keyManager.getPrivateKey("atvremote"), identity.publicKey) {
                asked = true
                onStep("En el TV acepta «¿Permitir depuración?» y marca «Permitir siempre»…")
            }
        } catch (e: IOException) {
            throw IOException(
                if (asked) "El TV no aceptó la conexión. Vuelve a intentarlo y elige «Permitir» en el TV."
                else "El TV no responde. Revisa que la depuración por red esté activada y que ambos estén en el mismo Wi-Fi.",
                e,
            )
        }
        tv.use {
            val apk = File(context.cacheDir, "david-launcher-tv.apk")
            try {
                onStep("Descargando David Launcher TV…")
                download(apk)
                val total = apk.length()
                var shown = -1L
                val result = apk.inputStream().use { input ->
                    tv.exec("cmd package install -r -S $total", input) { sent ->
                        val pct = sent * 100 / total
                        if (pct != shown) { shown = pct; onStep("Instalando… $pct %") }
                    }
                }
                if (!result.contains("Success")) throw IOException(explain(result))
            } finally {
                apk.delete()
            }
            onStep("Configurando…")
            tv.exec("${AdbLink.grantControl(PKG)}; cmd package set-home-activity $PKG/.MainActivity; am start -n $PKG/.MainActivity")
        }
    }

    private fun explain(result: String): String = when {
        "UPDATE_INCOMPATIBLE" in result ->
            "El TV ya tiene una versión firmada con otra llave. Desinstálala en el TV y vuelve a intentarlo (se pierden sus ajustes y fondos)."
        "INSUFFICIENT_STORAGE" in result -> "El TV no tiene espacio libre suficiente."
        else -> "El TV rechazó la instalación: ${result.take(200).ifBlank { "sin respuesta" }}"
    }

    private fun download(dest: File) {
        val conn = (URL(APK_URL).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
        }
        try {
            if (conn.responseCode != 200) throw IOException("No se pudo descargar el launcher (HTTP ${conn.responseCode}).")
            conn.inputStream.use { input -> dest.outputStream().use { input.copyTo(it) } }
        } finally {
            conn.disconnect()
        }
    }
}

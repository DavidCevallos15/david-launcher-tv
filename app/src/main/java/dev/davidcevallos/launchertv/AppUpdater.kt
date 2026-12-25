package dev.davidcevallos.launchertv

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Comprueba y descarga actualizaciones firmadas desde GitHub Releases sin desinstalar la app
 * ni borrar configuración o fondos propios. Verifica la integridad SHA-256 contra SHA256SUMS.txt.
 */
object AppUpdater {

    private const val LATEST_API = "https://api.github.com/repos/DavidCevallos15/david-launcher-tv/releases/latest"
    private const val APK_ASSET_NAME = "david-launcher-tv.apk"
    private const val SUMS_ASSET_NAME = "SHA256SUMS.txt"

    data class ReleaseInfo(
        val tagName: String,
        val apkUrl: String,
        val sumsUrl: String?,
        val notes: String,
    )

    sealed class CheckResult {
        data class UpdateAvailable(val release: ReleaseInfo, val currentVersion: String) : CheckResult()
        data class UpToDate(val currentVersion: String) : CheckResult()
        data class Error(val message: String) : CheckResult()
    }

    sealed class DownloadResult {
        data class Ready(val apkFile: File) : DownloadResult()
        data class Error(val message: String) : DownloadResult()
    }

    fun currentVersionName(activity: Activity): String = runCatching {
        @Suppress("DEPRECATION")
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "0.0.0"
    }.getOrDefault("0.0.0")

    /** Consulta la última release pública en GitHub (ejecutar fuera del hilo principal). */
    fun check(activity: Activity): CheckResult {
        val current = currentVersionName(activity)
        return try {
            val jsonText = httpGetText(LATEST_API)
            val root = JSONObject(jsonText)
            val tag = root.optString("tag_name", "").trim()
            val assets = root.optJSONArray("assets")
            var apkUrl: String? = null
            var sumsUrl: String? = null
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    when (a.optString("name")) {
                        APK_ASSET_NAME -> apkUrl = a.optString("browser_download_url")
                        SUMS_ASSET_NAME -> sumsUrl = a.optString("browser_download_url")
                    }
                }
            }
            if (tag.isEmpty() || apkUrl.isNullOrEmpty()) {
                return CheckResult.Error("No se encontró un APK publicado en la última versión.")
            }
            if (isNewerVersion(tag, current)) {
                CheckResult.UpdateAvailable(
                    ReleaseInfo(tag, apkUrl, sumsUrl, root.optString("body", "").take(400)),
                    current,
                )
            } else {
                CheckResult.UpToDate(current)
            }
        } catch (e: Exception) {
            CheckResult.Error("No se pudo comprobar actualizaciones: ${e.message ?: "sin conexión"}")
        }
    }

    /** Descarga el APK y valida su SHA-256 contra SHA256SUMS.txt si existe (ejecutar fuera del hilo principal). */
    fun downloadAndVerify(activity: Activity, release: ReleaseInfo, onProgress: (Int) -> Unit): DownloadResult {
        val updatesDir = File(activity.cacheDir, "updates").apply { mkdirs() }
        updatesDir.listFiles()?.forEach { it.delete() }
        val apkFile = File(updatesDir, APK_ASSET_NAME)

        return try {
            val expectedSha = release.sumsUrl?.let { url ->
                runCatching { parseExpectedSha256(httpGetText(url), APK_ASSET_NAME) }.getOrNull()
            }
            downloadFile(release.apkUrl, apkFile, onProgress)
            if (expectedSha != null) {
                val actualSha = sha256File(apkFile)
                if (!actualSha.equals(expectedSha, ignoreCase = true)) {
                    apkFile.delete()
                    return DownloadResult.Error("La verificación de seguridad SHA-256 falló. Actualización cancelada.")
                }
            }
            DownloadResult.Ready(apkFile)
        } catch (e: Exception) {
            runCatching { apkFile.delete() }
            DownloadResult.Error("Error descargando actualización: ${e.message ?: "desconocido"}")
        }
    }

    /** Abre el instalador del sistema encima de la versión actual (sin desinstalar). */
    fun installApk(activity: Activity, apkFile: File): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !activity.packageManager.canRequestPackageInstalls()) {
            val perm = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}"),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { activity.startActivity(perm) }
            return false
        }
        val contentUri = Uri.parse("content://${activity.packageName}.apkprovider/${apkFile.name}")
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(contentUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { activity.startActivity(intent); true }.getOrDefault(false)
    }

    /** Compara dos versiones semver (ignora el prefijo 'v'); con los mismos números, la final supera a la de prueba ('-beta.1'). */
    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val r = parseSemver(remote)
        val l = parseSemver(local)
        for (i in 0..2) {
            if (r[i] != l[i]) return r[i] > l[i]
        }
        return '-' in local && '-' !in remote
    }

    private fun parseSemver(raw: String): IntArray {
        val clean = raw.trim().removePrefix("v").removePrefix("V").substringBefore('-')
        val parts = clean.split('.')
        return IntArray(3) { i -> parts.getOrNull(i)?.toIntOrNull() ?: 0 }
    }

    private fun parseExpectedSha256(sumsText: String, fileName: String): String? =
        sumsText.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.endsWith(fileName) }
            ?.split(Regex("\\s+"))
            ?.firstOrNull()
            ?.takeIf { it.length == 64 }

    private fun httpGetText(urlStr: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "DavidLauncherTV")
        }
        return try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadFile(urlStr: String, dest: File, onProgress: (Int) -> Unit) {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "DavidLauncherTV")
        }
        try {
            if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong
            conn.inputStream.use { input ->
                dest.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024)
                    var readTotal = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        readTotal += n
                        if (total > 0) {
                            val pct = ((readTotal * 100) / total).toInt().coerceIn(0, 100)
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
        } finally {
            conn.disconnect()
        }
    }

    private fun sha256File(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}

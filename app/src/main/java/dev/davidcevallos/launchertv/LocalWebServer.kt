package dev.davidcevallos.launchertv

import android.content.Context
import android.os.StatFs
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Servidor HTTP/1.1 local minimalista en Kotlin puro sobre [ServerSocket] (cero dependencias externas).
 *
 * Seguridad por defecto:
 *  - Acepta exclusivamente conexiones desde la red local privada (RFC 1918 / link-local).
 *  - Autenticación mediante PIN efímero (6 dígitos) o token autorizado, validado en tiempo constante.
 *  - Bloqueo temporal tras 5 intentos fallidos por IP.
 *  - Subidas en streaming directo a disco mediante [BoundedInputStream] (sin cargar videos en RAM).
 */
class LocalWebServer(
    private val context: Context,
    private val preferredPort: Int = LauncherConfig.UPLOAD_DEFAULT_PORT,
    private val tokenValidator: ((String) -> Boolean)? = null,
    private val extraGetHandler: ((path: String, query: Map<String, String>) -> HttpResponse?)? = null,
    private val extraPostHandler: ((path: String, body: String, token: String) -> HttpResponse?)? = null,
    private val wsUpgradeHandler: ((path: String, headers: Map<String, String>, query: Map<String, String>, socket: Socket, input: BufferedInputStream, output: OutputStream) -> Boolean)? = null,
    private val onEvent: ((String) -> Unit)? = null,
) {
    data class HttpResponse(
        val status: Int,
        val statusText: String,
        val contentType: String,
        val body: ByteArray,
        /** Si no es null se envía en streaming en lugar de [body] (un video no cabe en la RAM del TV). */
        val file: File? = null,
    )

    private val running = AtomicBoolean(false)
    private val rng = SecureRandom()
    private val store = WallpaperStore(context)
    private val importer = WallpaperImporter(context)
    private val failedByIp = ConcurrentHashMap<String, Pair<Int, Long>>()

    @Volatile var pin: String = generatePin(); private set
    @Volatile var port: Int = 0; private set
    @Volatile var lastActivityAt: Long = System.currentTimeMillis(); private set

    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    private var workers: ExecutorService? = null

    fun start(): Int {
        if (!running.compareAndSet(false, true)) return port
        lastActivityAt = System.currentTimeMillis()
        val bindIp = LanNetwork.findLocalIpv4()
        val bindAddr = bindIp?.let { runCatching { InetAddress.getByName(it) }.getOrNull() }
        val ss = try {
            if (bindAddr != null) ServerSocket(preferredPort, 16, bindAddr) else ServerSocket(preferredPort, 16)
        } catch (_: Exception) {
            if (bindAddr != null) ServerSocket(0, 16, bindAddr) else ServerSocket(0, 16)
        }
        serverSocket = ss
        port = ss.localPort
        // Cada WebSocket ocupa un hilo mientras vive; con 3 hilos dos pestañas zombis dejaban el servidor sin responder.
        workers = Executors.newFixedThreadPool(8)
        acceptThread = Thread({ acceptLoop(ss) }, "local-http-accept").apply {
            isDaemon = true
            start()
        }
        return port
    }

    fun regeneratePin(): String {
        pin = generatePin()
        failedByIp.clear()
        lastActivityAt = System.currentTimeMillis()
        return pin
    }

    fun stop() {
        if (!running.compareAndSet(false, false)) return
        runCatching { serverSocket?.close() }
        serverSocket = null
        workers?.shutdownNow()
        workers = null
        acceptThread = null
    }

    private fun acceptLoop(ss: ServerSocket) {
        while (running.get()) {
            val client = try {
                ss.accept()
            } catch (_: Exception) {
                break
            }
            if (!LanNetwork.isPrivateLan(client.inetAddress)) {
                Log.w(TAG, "Conexión rechazada fuera de LAN: ${client.inetAddress?.hostAddress}")
                runCatching { client.close() }
                continue
            }
            workers?.execute { handleClient(client) }
        }
    }

    private fun handleClient(socket: Socket) {
        var keepOpenForWs = false
        try {
            socket.soTimeout = 20_000
            val input = BufferedInputStream(socket.getInputStream(), 16 * 1024)
            val output = socket.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(' ')
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val rawTarget = parts[1]
            val path = rawTarget.substringBefore('?')
            val query = parseQuery(rawTarget.substringAfter('?', ""))

            val headers = LinkedHashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            lastActivityAt = System.currentTimeMillis()
            val clientIp = socket.inetAddress?.hostAddress ?: "unknown"

            // Permitir actualización a WebSocket (usado por Fase 5A Control Web / iPhone)
            if (headers["upgrade"]?.equals("websocket", ignoreCase = true) == true && wsUpgradeHandler != null) {
                if (wsUpgradeHandler.invoke(path, headers, query, socket, input, output)) {
                    keepOpenForWs = true
                    return
                }
            }

            if (method == "OPTIONS") {
                send(output, HttpResponse(204, "No Content", "text/plain", ByteArray(0)))
                return
            }

            val response = route(method, path, query, headers, input, clientIp)
            send(output, response)
        } catch (e: Exception) {
            if (running.get()) Log.w(TAG, "Error atendiendo petición HTTP", e)
        } finally {
            if (!keepOpenForWs) runCatching { socket.close() }
        }
    }

    private fun route(
        method: String,
        path: String,
        query: Map<String, String>,
        headers: Map<String, String>,
        input: BufferedInputStream,
        clientIp: String,
    ): HttpResponse {
        // Rutas públicas (solo assets de interfaz web, sin exponer datos ni archivos del dispositivo)
        if (method == "GET") {
            if (path == "/" || path == "/index.html") {
                val html = readAsset("web/upload.html")
                return HttpResponse(200, "OK", "text/html; charset=utf-8", html)
            }
            extraGetHandler?.invoke(path, query)?.let { return it }
        }

        // Todas las rutas /api/* requieren autenticación
        if (isRateLimited(clientIp)) {
            return jsonError(429, "Demasiados intentos fallidos. Espera 60 segundos.")
        }
        val token = headers["x-auth-token"] ?: query["t"].orEmpty()
        if (!isAuthorized(token)) {
            recordAuthFailure(clientIp)
            return jsonError(401, "PIN o token inválido. Revisa el código en la pantalla del TV.")
        }
        failedByIp.remove(clientIp)

        return when {
            method == "GET" && path == "/api/status" -> handleStatus()
            method == "GET" && path == "/api/wallpapers" -> handleListWallpapers()
            method == "GET" && path.startsWith("/api/wallpapers/") && path.endsWith("/file") ->
                handleWallpaperFile(decodeSegment(path.removePrefix("/api/wallpapers/").removeSuffix("/file")))
            method == "POST" && path == "/api/upload" -> handleUpload(headers, input)
            method == "POST" && path == "/api/wallpapers/reset" -> handleResetWallpapers()
            method == "POST" && path.startsWith("/api/wallpapers/") && path.endsWith("/select") -> {
                val id = decodeSegment(path.removePrefix("/api/wallpapers/").removeSuffix("/select"))
                handleSelectWallpaper(id)
            }
            method == "POST" && path.startsWith("/api/wallpapers/") && path.endsWith("/rename") -> {
                val id = decodeSegment(path.removePrefix("/api/wallpapers/").removeSuffix("/rename"))
                val body = readSmallBody(headers, input)
                handleRenameWallpaper(id, body)
            }
            method == "DELETE" && path.startsWith("/api/wallpapers/") -> {
                val id = decodeSegment(path.removePrefix("/api/wallpapers/"))
                handleDeleteWallpaper(id)
            }
            method == "GET" && path == "/api/apps" -> handleListApps()
            method == "POST" && path == "/api/launch" -> handleLaunchApp(readSmallBody(headers, input))
            method == "POST" && extraPostHandler != null -> {
                val body = readSmallBody(headers, input)
                extraPostHandler.invoke(path, body, token) ?: jsonError(404, "Ruta no encontrada")
            }
            else -> jsonError(404, "Ruta no encontrada")
        }
    }

    private fun handleStatus(): HttpResponse {
        val freeMb = runCatching { StatFs(store.dir.absolutePath).availableBytes / (1024 * 1024) }.getOrDefault(0L)
        val usedMb = store.totalUserBytes() / (1024 * 1024)
        val json = JSONObject()
            .put("app", "David Launcher TV")
            .put("maxImageMb", LauncherConfig.MAX_IMAGE_UPLOAD_BYTES / (1024 * 1024))
            .put("maxVideoMb", LauncherConfig.MAX_VIDEO_UPLOAD_BYTES / (1024 * 1024))
            .put("maxVideoSec", LauncherConfig.MAX_VIDEO_DURATION_MS / 1000)
            .put("quotaMb", LauncherConfig.MAX_WALLPAPER_QUOTA_BYTES / (1024 * 1024))
            .put("usedMb", usedMb)
            .put("freeMb", freeMb)
        return jsonOk(json)
    }

    private fun handleListWallpapers(): HttpResponse {
        store.invalidateCache()
        val selected = store.selectedId
        val arr = JSONArray()
        store.files().forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("name", item.name)
                    .put("kind", item.kind.name.lowercase())
                    .put("sizeKb", (item.file?.length() ?: 0L) / 1024)
                    .put("active", item.id == selected),
            )
        }
        return jsonOk(JSONObject().put("selectedId", selected).put("items", arr))
    }

    /** Archivo original, para que el teléfono guarde una copia que sobreviva a "Borrar datos" en el TV. */
    private fun handleWallpaperFile(id: String): HttpResponse {
        val file = store.files().firstOrNull { it.id == id }?.file ?: return jsonError(404, "Fondo no encontrado.")
        return HttpResponse(200, "OK", "application/octet-stream", ByteArray(0), file)
    }

    private fun handleUpload(headers: Map<String, String>, input: BufferedInputStream): HttpResponse {
        val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
        val maxLimit = maxOf(LauncherConfig.MAX_IMAGE_UPLOAD_BYTES, LauncherConfig.MAX_VIDEO_UPLOAD_BYTES)
        if (contentLength <= 0L) {
            return jsonError(411, "Falta el tamaño del archivo (Content-Length).")
        }
        if (contentLength > maxLimit) {
            return jsonError(413, "El archivo supera el límite máximo (${maxLimit / (1024 * 1024)} MB).")
        }
        val rawName = headers["x-filename"]?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
        val bounded = BoundedInputStream(input, contentLength)
        return when (val result = importer.importStream(bounded, rawName, contentLength)) {
            is WallpaperImporter.Result.Success -> {
                val item = result.item
                val applyNow = headers["x-apply"]?.equals("true", ignoreCase = true) == true
                if (applyNow) store.select(item.id)
                onEvent?.invoke("✓ Recibido: ${item.name}")
                jsonOk(
                    JSONObject()
                        .put("ok", true)
                        .put("id", item.id)
                        .put("name", item.name)
                        .put("kind", item.kind.name.lowercase()),
                )
            }
            is WallpaperImporter.Result.Error -> {
                onEvent?.invoke("✗ Rechazado: ${result.message}")
                jsonError(result.httpCode, result.message)
            }
        }
    }

    private fun handleSelectWallpaper(id: String): HttpResponse {
        if (id != WallpaperStore.AUTO && store.all().none { it.id == id }) {
            return jsonError(404, "Fondo no encontrado.")
        }
        store.select(id)
        onEvent?.invoke("Fondo aplicado: $id")
        return jsonOk(JSONObject().put("ok", true).put("selectedId", id))
    }

    private fun handleRenameWallpaper(id: String, body: String): HttpResponse {
        val name = runCatching { JSONObject(body).optString("name", "") }.getOrDefault("")
        if (!store.rename(id, name)) return jsonError(400, "No se pudo renombrar ese fondo.")
        onEvent?.invoke("Renombrado: $name")
        return jsonOk(JSONObject().put("ok", true))
    }

    private fun handleDeleteWallpaper(id: String): HttpResponse {
        if (!store.delete(id)) return jsonError(404, "No se pudo eliminar ese fondo.")
        onEvent?.invoke("Eliminado: $id")
        return jsonOk(JSONObject().put("ok", true))
    }

    private fun handleResetWallpapers(): HttpResponse {
        val count = store.resetToDefaults()
        onEvent?.invoke("Fondos restablecidos por defecto ($count eliminados)")
        return jsonOk(JSONObject().put("ok", true).put("deleted", count))
    }

    private fun handleListApps(): HttpResponse {
        val apps = AppRepository(context).allApps()
        val arr = JSONArray()
        apps.forEach { a ->
            arr.put(JSONObject().put("label", a.label).put("package", a.packageName))
        }
        return jsonOk(JSONObject().put("apps", arr))
    }

    private fun handleLaunchApp(body: String): HttpResponse {
        val pkg = runCatching { JSONObject(body).optString("package", "").trim() }.getOrDefault("")
        if (pkg.isEmpty()) return jsonError(400, "Falta el paquete de la app.")
        val launched = AppLauncher.launchFromService(context, pkg)
        if (!launched) return jsonError(404, "No se encontró o no se pudo abrir $pkg en el TV.")
        onEvent?.invoke("Abriendo $pkg")
        return jsonOk(JSONObject().put("ok", true))
    }

    private fun isAuthorized(token: String): Boolean {
        if (token.isEmpty()) return false
        val expected = pin.toByteArray(Charsets.UTF_8)
        val actual = token.toByteArray(Charsets.UTF_8)
        if (expected.size == actual.size && MessageDigest.isEqual(expected, actual)) return true
        return tokenValidator?.invoke(token) == true
    }

    private fun isRateLimited(ip: String): Boolean {
        val entry = failedByIp[ip] ?: return false
        val (count, until) = entry
        if (System.currentTimeMillis() > until) {
            failedByIp.remove(ip)
            return false
        }
        return count >= MAX_AUTH_FAILURES
    }

    private fun recordAuthFailure(ip: String) {
        val now = System.currentTimeMillis()
        val prev = failedByIp[ip]
        val nextCount = if (prev != null && now <= prev.second) prev.first + 1 else 1
        failedByIp[ip] = nextCount to (now + LOCKOUT_MS)
    }

    private fun readSmallBody(headers: Map<String, String>, input: BufferedInputStream): String {
        val len = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 64 * 1024) ?: 0
        if (len == 0) return ""
        val buf = ByteArray(len)
        var offset = 0
        while (offset < len) {
            val n = input.read(buf, offset, len - offset)
            if (n < 0) break
            offset += n
        }
        return String(buf, 0, offset, Charsets.UTF_8)
    }

    private fun readLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream(128)
        while (out.size() < 8192) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("UTF-8")
    }

    private fun send(output: OutputStream, res: HttpResponse) {
        val header = buildString {
            append("HTTP/1.1 ${res.status} ${res.statusText}\r\n")
            append("Content-Type: ${res.contentType}\r\n")
            append("Content-Length: ${res.file?.length() ?: res.body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(Charsets.US_ASCII))
        if (res.file != null) res.file.inputStream().use { it.copyTo(output) } else output.write(res.body)
        output.flush()
    }

    private fun readAsset(assetPath: String): ByteArray =
        runCatching { context.assets.open(assetPath).use { it.readBytes() } }
            .getOrElse { "<h1>David Launcher TV</h1>".toByteArray(Charsets.UTF_8) }

    private fun parseQuery(raw: String): Map<String, String> {
        if (raw.isEmpty()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        raw.split('&').forEach { part ->
            val eq = part.indexOf('=')
            if (eq > 0) {
                val k = decodeSegment(part.substring(0, eq))
                val v = decodeSegment(part.substring(eq + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun decodeSegment(s: String): String =
        runCatching { URLDecoder.decode(s, "UTF-8") }.getOrDefault(s)

    private fun generatePin(): String = "%06d".format(rng.nextInt(1_000_000))

    /** Stream acotado exactamente a [remaining] bytes para leer cuerpos HTTP sin leer de más. */
    private class BoundedInputStream(private val delegate: InputStream, private var remaining: Long) : InputStream() {
        override fun read(): Int {
            if (remaining <= 0L) return -1
            val b = delegate.read()
            if (b >= 0) remaining--
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (remaining <= 0L) return -1
            val toRead = minOf(len.toLong(), remaining).toInt()
            val n = delegate.read(b, off, toRead)
            if (n > 0) remaining -= n
            return n
        }
    }

    companion object {
        private const val TAG = "LocalWebServer"
        private const val MAX_AUTH_FAILURES = 5
        private const val LOCKOUT_MS = 60_000L

        fun jsonOk(obj: JSONObject): HttpResponse =
            HttpResponse(200, "OK", "application/json; charset=utf-8", obj.toString().toByteArray(Charsets.UTF_8))

        fun jsonError(code: Int, message: String): HttpResponse =
            HttpResponse(
                code,
                when (code) {
                    400 -> "Bad Request"
                    401 -> "Unauthorized"
                    404 -> "Not Found"
                    411 -> "Length Required"
                    413 -> "Payload Too Large"
                    415 -> "Unsupported Media Type"
                    422 -> "Unprocessable Entity"
                    429 -> "Too Many Requests"
                    507 -> "Insufficient Storage"
                    else -> "Error"
                },
                "application/json; charset=utf-8",
                JSONObject().put("error", message).toString().toByteArray(Charsets.UTF_8),
            )
    }
}

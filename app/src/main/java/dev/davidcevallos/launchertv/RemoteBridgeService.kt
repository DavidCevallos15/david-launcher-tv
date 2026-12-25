package dev.davidcevallos.launchertv

import android.app.Instrumentation
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.KeyEvent
import dev.davidcevallos.tvremote.core.Keys
import dev.davidcevallos.tvremote.core.Remote
import dev.davidcevallos.tvremote.core.RemoteSession
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Servicio local opt-in para controlar el TV y subir fondos desde iPhone (Safari PWA) o cualquier navegador.
 *
 * - Expone `http://<IP_TV>:8766/remote` (PWA instalable en pantalla de inicio en iOS) y `ws://<IP_TV>:8766/ws/remote`.
 * - Conecta por loopback (127.0.0.1:6466 / IP LAN:6466) a Android TV Remote Service usando `:remote-core`
 *   para controlar D-pad, volumen, teclado IME y teclas dentro de cualquier app (Netflix, YouTube, Ajustes…).
 * - Incluso sin emparejar loopback, permite lanzar apps instaladas (AppLauncher), gestionar fondos y controlar música.
 */
class RemoteBridgeService : Service() {

    private val io = Executors.newSingleThreadExecutor()
    private val clients = CopyOnWriteArrayList<WebSocketConn>()
    private lateinit var prefs: LauncherPrefs
    private lateinit var tokenStore: WebRemoteTokenStore

    private var webServer: LocalWebServer? = null
    @Volatile private var remoteSession: RemoteSession? = null
    @Volatile private var bridgeReady = false
    @Volatile private var lastVolume = ""
    val adb: AdbBridge by lazy {
        AdbBridge(applicationContext) {
            if (adb.isReady) RemoteAccessibilityService.ensureEnabled(this) // ADB acaba de conceder el permiso
            broadcastState()
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = LauncherPrefs(this)
        tokenStore = WebRemoteTokenStore(this)
        instance = this
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundSafe()
        if (webServer == null) {
            startWebServer()
            connectLoopbackAsync()
        }
        // Siempre: con el control encendido, todos sus botones deben funcionar.
        adb.start()
        RemoteAccessibilityService.ensureEnabled(this)
        return START_STICKY
    }

    override fun onDestroy() {
        instance = null
        clients.forEach { it.close() }
        clients.clear()
        runCatching { remoteSession?.close() }
        remoteSession = null
        adb.stop()
        webServer?.stop()
        webServer = null
        io.shutdownNow()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    fun currentPin(): String = webServer?.pin.orEmpty()
    fun currentPort(): Int = webServer?.port ?: WEB_REMOTE_PORT
    fun isBridgeConnected(): Boolean = bridgeReady
    fun onControlModeChanged() = broadcastState()

    /** adb = todas las teclas y texto; a11y = Atrás/Inicio/flechas/OK; basic = volumen, media y apps. */
    private fun controlMode(): String = when {
        bridgeReady || adb.isReady -> "adb"
        RemoteAccessibilityService.instance != null -> "a11y"
        else -> "basic"
    }
    fun regeneratePin(): String = webServer?.regeneratePin().orEmpty()

    private fun startWebServer() {
        val srv = LocalWebServer(
            context = applicationContext,
            preferredPort = WEB_REMOTE_PORT,
            tokenValidator = { token -> tokenStore.isValid(token) },
            extraGetHandler = { path, _ -> handleExtraGet(path) },
            extraPostHandler = { path, body, token -> handleExtraPost(path, body, token) },
            wsUpgradeHandler = { path, headers, query, socket, input, output ->
                handleWebSocket(path, headers, query, socket, input, output)
            },
        )
        runCatching { srv.start() }
            .onSuccess { webServer = srv }
            .onFailure { Log.w(TAG, "No se pudo iniciar servidor Web Remote", it) }
    }

    private fun handleExtraGet(path: String): LocalWebServer.HttpResponse? = when (path) {
        "/remote", "/remote/" -> LocalWebServer.HttpResponse(
            200, "OK", "text/html; charset=utf-8", readAsset("web/remote.html"),
        )
        "/manifest.json" -> LocalWebServer.HttpResponse(
            200, "OK", "application/manifest+json; charset=utf-8", readAsset("web/manifest.json"),
        )
        "/icon.svg" -> LocalWebServer.HttpResponse(
            200, "OK", "image/svg+xml; charset=utf-8", ICON_SVG.toByteArray(Charsets.UTF_8),
        )
        else -> null
    }

    private fun handleExtraPost(path: String, body: String, token: String): LocalWebServer.HttpResponse? = when (path) {
        "/api/pair" -> {
            val device = runCatching { JSONObject(body).optString("device", "iPhone") }.getOrDefault("iPhone")
            val issued = tokenStore.issueToken(device)
            LocalWebServer.jsonOk(
                JSONObject()
                    .put("ok", true)
                    .put("token", issued)
                    .put("bridgeConnected", bridgeReady || adb.isReady),
            )
        }
        "/api/unpair" -> {
            tokenStore.revoke(token)
            LocalWebServer.jsonOk(JSONObject().put("ok", true))
        }
        // Respaldo HTTP de los comandos WS: si Safari aún no reabrió el socket, el botón igual funciona.
        "/api/cmd" -> {
            handleWsCommand(body)
            LocalWebServer.jsonOk(JSONObject().put("ok", true).put("mode", controlMode()))
        }
        else -> null
    }

    private fun handleWebSocket(
        path: String,
        headers: Map<String, String>,
        query: Map<String, String>,
        socket: java.net.Socket,
        input: java.io.BufferedInputStream,
        output: java.io.OutputStream,
    ): Boolean {
        if (path != "/ws/remote") return false
        val token = query["t"].orEmpty()
        val pinMatch = token == webServer?.pin
        if (!pinMatch && !tokenStore.isValid(token)) return false

        val ws = WebSocketConn.accept(headers, socket, input, output) ?: return false
        clients += ws
        RemoteAccessibilityService.ensureEnabled(this)
        ws.sendText(buildStateJson())
        ws.readLoop(
            onMessage = { raw -> handleWsCommand(raw) },
            onClose = { clients.remove(ws) },
        )
        return true
    }

    private fun handleWsCommand(raw: String) {
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return
        when (obj.optString("type")) {
            "key" -> {
                val code = obj.optInt("code", -1)
                val dir = obj.optInt("dir", Remote.SHORT)
                if (code <= 0) return
                val session = remoteSession
                val a11y = RemoteAccessibilityService.instance
                when {
                    session != null && bridgeReady -> session.key(code, dir)
                    adb.isReady -> adb.key(code, dir)
                    BaseActivity.inFront && code in OWN_WINDOW_KEYS && keyToOwnWindow(code, dir) -> Unit
                    // Accesibilidad solo entiende pulsaciones: ignora el "soltar" de un mantener.
                    a11y != null && dir != Remote.END_LONG && a11y.handleKey(code) -> Unit
                    dir != Remote.END_LONG -> handleLocalFallbackKey(code)
                }
            }
            "text" -> {
                val value = obj.optString("value", "")
                val submit = obj.optBoolean("submit", false)
                val session = remoteSession
                val a11y = RemoteAccessibilityService.instance
                val needsUnicode = value.any { it.code > 0x7E }
                when {
                    session != null && bridgeReady -> {
                        if (value.isNotEmpty()) session.type(value)
                        if (submit) session.key(Keys.ENTER)
                    }
                    // Tildes y ñ: solo accesibilidad las escribe exactas (reemplaza el campo entero).
                    needsUnicode && a11y != null && a11y.setText(value, submit && !adb.isReady) -> {
                        if (submit && adb.isReady) adb.key(Keys.ENTER, Remote.SHORT)
                    }
                    adb.isReady -> {
                        if (value.isNotEmpty()) adb.text(value)
                        if (submit) adb.key(Keys.ENTER, Remote.SHORT)
                    }
                    else -> a11y?.setText(value, submit)
                }
            }
            "launch" -> {
                val pkg = obj.optString("package", "").trim()
                if (pkg.isNotEmpty()) AppLauncher.launchFromService(this, pkg)
            }
        }
    }

    /**
     * Flechas, OK y Atrás dentro del propio launcher, sin ningún permiso. Android 12+ lo rechaza con
     * SecurityException, igual que si la ventana enfocada es de otra app: entonces sigue accesibilidad.
     */
    private fun keyToOwnWindow(code: Int, dir: Int): Boolean {
        fun send(action: Int) = runCatching { Instrumentation().sendKeySync(KeyEvent(action, code)) }.isSuccess
        if (dir == Remote.END_LONG) return send(KeyEvent.ACTION_UP)
        if (!send(KeyEvent.ACTION_DOWN)) return false
        // Si el "soltar" falla es porque la pulsación ya abrió otra app: la tecla cuenta como atendida.
        if (dir != Remote.START_LONG) send(KeyEvent.ACTION_UP)
        return true
    }

    /** Cuando el puente loopback no está emparejado aún, teclas multimedia/Home siguen funcionando localmente. */
    private fun handleLocalFallbackKey(code: Int) {
        when (code) {
            Keys.HOME -> runCatching {
                startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME)
                        .setPackage(packageName)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            Keys.SETTINGS -> runCatching {
                startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            Keys.MEDIA_PLAY_PAUSE -> runCatching { MediaHub.playPause() }
            Keys.MEDIA_NEXT -> runCatching { MediaHub.next() }
            Keys.MEDIA_PREVIOUS -> runCatching { MediaHub.previous() }
            Keys.VOLUME_UP, Keys.VOLUME_DOWN, Keys.VOLUME_MUTE -> runCatching {
                val dir = when (code) {
                    Keys.VOLUME_UP -> AudioManager.ADJUST_RAISE
                    Keys.VOLUME_DOWN -> AudioManager.ADJUST_LOWER
                    else -> AudioManager.ADJUST_TOGGLE_MUTE
                }
                getSystemService(AudioManager::class.java)
                    .adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
            }
        }
    }

    private fun connectLoopbackAsync() {
        if (prefs.bridgeTvCertSha256 == null) return
        io.execute { connectLoopback() }
    }

    /** Corre en [io]. Devuelve null si conectó, o el último error. */
    private fun connectLoopback(): String? {
        val pinnedCert = prefs.bridgeTvCertSha256 ?: return "sin emparejar"
        runCatching { remoteSession?.close() }
        remoteSession = null
        bridgeReady = false
        val identity = BridgeIdentityStore.loadOrCreate(this)
        val hosts = listOfNotNull("127.0.0.1", LanNetwork.findLocalIpv4()).distinct()
        var lastErr = "Remote Service inactivo"
        for (h in hosts) {
            try {
                remoteSession = RemoteSession.connect(
                    host = h,
                    identity = identity,
                    pinnedSha256 = pinnedCert,
                    listener = bridgeListener,
                    model = "David Launcher Web",
                )
                return null
            } catch (e: Exception) {
                lastErr = e.message ?: e.javaClass.simpleName
                Log.w(TAG, "Puente loopback no conectó en $h: $lastErr")
            }
        }
        broadcastState()
        return lastErr
    }

    private val bridgeListener = object : RemoteSession.Listener {
        override fun onReady(tvModel: String, features: Int) {
            bridgeReady = true
            broadcastState()
        }

        override fun onVolume(level: Int, max: Int, muted: Boolean) {
            lastVolume = if (muted) "Silenciado" else "Vol $level"
            broadcastState()
        }

        override fun onDisconnected(error: Throwable?) {
            bridgeReady = false
            remoteSession = null
            broadcastState()
        }
    }

    private fun buildStateJson(): String = JSONObject()
        .put("type", "state")
        .put("bridgeConnected", bridgeReady || adb.isReady)
        .put("mode", controlMode())
        .put("volume", lastVolume)
        .put("canOpen", canOpenFromBackground(this) || adb.isReady)
        .toString()

    private fun broadcastState() {
        val payload = buildStateJson()
        clients.forEach { it.sendText(payload) }
    }

    private fun readAsset(assetPath: String): ByteArray =
        runCatching { assets.open(assetPath).use { it.readBytes() } }.getOrElse { ByteArray(0) }

    private fun startForegroundSafe() {
        val channelId = "web_remote"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(channelId, "Control Web (teléfono / navegador)", NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
            val notif = Notification.Builder(this, channelId)
                .setContentTitle("David Launcher TV · Control Web activo")
                .setContentText("Disponible en tu red Wi-Fi local")
                .setSmallIcon(R.drawable.ic_launcher)
                .build()
            startForeground(NOTIF_ID, notif)
        }
    }

    companion object {
        private const val TAG = "RemoteBridgeService"
        private const val NOTIF_ID = 42
        const val WEB_REMOTE_PORT = 8766

        private val OWN_WINDOW_KEYS = setOf(
            Keys.BACK, Keys.DPAD_UP, Keys.DPAD_DOWN, Keys.DPAD_LEFT, Keys.DPAD_RIGHT, Keys.DPAD_CENTER, Keys.ENTER,
        )

        @Volatile var instance: RemoteBridgeService? = null; private set

        fun startIfEnabled(context: Context) {
            if (!LauncherPrefs(context).webRemoteEnabled) return
            val i = Intent(context.applicationContext, RemoteBridgeService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.applicationContext.startForegroundService(i)
            } else {
                context.applicationContext.startService(i)
            }
        }

        /** Android 10+ bloquea abrir actividades desde un servicio salvo con "Mostrar sobre otras apps". */
        fun canOpenFromBackground(context: Context): Boolean =
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || Settings.canDrawOverlays(context)

        fun stop(context: Context) {
            RemoteAccessibilityService.turnOff(context)
            context.applicationContext.stopService(Intent(context.applicationContext, RemoteBridgeService::class.java))
        }

        private const val ICON_SVG =
            """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128"><rect width="128" height="128" rx="28" fill="#0b0d14"/><circle cx="64" cy="64" r="36" fill="none" stroke="#4da3ff" stroke-width="8"/><circle cx="64" cy="64" r="12" fill="#ffffff"/></svg>"""
    }
}

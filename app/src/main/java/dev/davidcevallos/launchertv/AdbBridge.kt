package dev.davidcevallos.launchertv

import android.content.Context
import android.util.Base64
import android.util.Log
import dev.davidcevallos.tvremote.core.AdbLink
import dev.davidcevallos.tvremote.core.AdbUnauthorizedException
import dev.davidcevallos.tvremote.core.Remote
import java.io.IOException
import java.net.ConnectException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Control completo por ADB local: el launcher se conecta al adbd del propio TV (127.0.0.1:5555),
 * se autentica con su llave RSA (el TV pregunta "¿Permitir depuración?" una sola vez, y solo
 * cuando alguien lo pide con [requestApproval]: nunca en mitad de una película) y arranca
 * [ShellInjector] como usuario shell para inyectar teclas y texto en cualquier app.
 * El servicio Remote de Google rechaza conexiones del propio TV; adbd no.
 */
class AdbBridge(private val context: Context, private val onChange: () -> Unit) {

    enum class Status { OFF, CONNECTING, WAITING_APPROVAL, READY, NEEDS_APPROVAL, NO_ADB, ERROR }

    @Volatile var status = Status.OFF; private set
    @Volatile var detail = ""; private set
    val isReady: Boolean get() = status == Status.READY

    private val running = AtomicBoolean(false)
    @Volatile private var link: AdbLink? = null
    private var worker: Thread? = null
    @Volatile private var mayPrompt = false
    private val wake = Semaphore(0)

    fun start() {
        if (!running.compareAndSet(false, true)) return
        worker = Thread({ loop() }, "adb-bridge").apply { isDaemon = true; start() }
    }

    /** Permite mostrar una vez el aviso del TV y reintenta ya, sin esperar al siguiente intento. */
    fun requestApproval() {
        if (isReady) return
        mayPrompt = true
        start()
        wake.release()
    }

    /** Al salir de la pantalla que lo pidió: el aviso ya no puede salir encima de otra app. true si seguía pendiente. */
    fun cancelApproval(): Boolean = mayPrompt.also { mayPrompt = false }

    fun stop() {
        running.set(false)
        link?.close()
        link = null
        worker?.interrupt()
        worker = null
        set(Status.OFF)
    }

    /** [dir] usa la convención de [Remote]: START_LONG = presionar, END_LONG = soltar, SHORT = pulsación. */
    fun key(code: Int, dir: Int) {
        val action = when (dir) { Remote.START_LONG -> 0; Remote.END_LONG -> 1; else -> 2 }
        link?.writeLine("k $code $action")
    }

    fun text(value: String) {
        link?.writeLine("t " + Base64.encodeToString(value.toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
    }

    /** Abre una actividad como shell: evita el bloqueo de Android 10+ sin "Mostrar sobre otras apps". */
    fun startActivity(component: String) {
        link?.writeLine("a $component")
    }

    private fun set(s: Status, d: String = "") {
        if (status == s && detail == d) return
        status = s
        detail = d
        onChange()
    }

    private fun loop() {
        var backoff = 2_000L
        while (running.get()) {
            try {
                set(Status.CONNECTING)
                val identity = BridgeIdentityStore.loadOrCreate(context)
                val priv = identity.keyManager.getPrivateKey("atvremote")
                val hosts = listOfNotNull("127.0.0.1", LanNetwork.findLocalIpv4()).distinct()
                var lastErr: Exception? = null
                var opened: AdbLink? = null
                for (h in hosts) {
                    try {
                        opened = AdbLink.open(
                            h, AdbLink.PORT, priv, identity.publicKey,
                            if (mayPrompt) ({ mayPrompt = false; set(Status.WAITING_APPROVAL) }) else null,
                        )
                        break
                    } catch (e: ConnectException) {
                        lastErr = e
                    }
                }
                val l = opened ?: throw lastErr ?: IOException("sin adbd")
                link = l
                mayPrompt = false // ya autorizado: el permiso para avisar no queda guardado para otra conexión
                // Una sola vez: con estos permisos el launcher mantiene activo su control por accesibilidad y abre apps
                // aunque haya otra delante, sin pedir nada más. Si el fabricante los bloquea, las teclas igual van por ADB.
                if (!RemoteAccessibilityService.canSelfEnable(context)) {
                    Log.i(TAG, "Permisos: " + l.exec(AdbLink.grantControl(context.packageName)))
                }
                val apk = context.applicationInfo.sourceDir
                l.startInjector("CLASSPATH='$apk' app_process / ${ShellInjector::class.java.name}")
                set(Status.READY)
                backoff = 2_000L
                l.awaitClosed()
                Log.w(TAG, "El inyector ADB se cerró; reconectando")
            } catch (e: AdbUnauthorizedException) {
                set(Status.NEEDS_APPROVAL)
            } catch (e: ConnectException) {
                set(Status.NO_ADB, "Activa la depuración por red en Opciones de desarrollador")
            } catch (e: InterruptedException) {
                break
            } catch (e: Exception) {
                Log.w(TAG, "ADB local falló", e)
                set(Status.ERROR, e.message ?: e.javaClass.simpleName)
            }
            link?.close()
            link = null
            if (!running.get()) break
            try { wake.tryAcquire(backoff, TimeUnit.MILLISECONDS); wake.drainPermits() } catch (_: InterruptedException) { break }
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    companion object {
        private const val TAG = "AdbBridge"
    }
}

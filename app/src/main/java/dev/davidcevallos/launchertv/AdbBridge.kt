package dev.davidcevallos.launchertv

import android.content.Context
import android.util.Base64
import android.util.Log
import dev.davidcevallos.tvremote.core.Remote
import java.io.BufferedInputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.math.BigInteger
import java.net.ConnectException
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.crypto.Cipher

/**
 * Control completo por ADB local: el launcher se conecta al adbd del propio TV (127.0.0.1:5555),
 * se autentica con su llave RSA (el TV pregunta "¿Permitir depuración?" una sola vez) y arranca
 * [ShellInjector] como usuario shell para inyectar teclas y texto en cualquier app.
 * El servicio Remote de Google rechaza conexiones del propio TV; adbd no.
 */
class AdbBridge(private val context: Context, private val onChange: () -> Unit) {

    enum class Status { OFF, CONNECTING, WAITING_APPROVAL, READY, NO_ADB, ERROR }

    @Volatile var status = Status.OFF; private set
    @Volatile var detail = ""; private set
    val isReady: Boolean get() = status == Status.READY

    private val running = AtomicBoolean(false)
    @Volatile private var link: AdbLink? = null
    private var worker: Thread? = null

    fun start() {
        if (!running.compareAndSet(false, true)) return
        worker = Thread({ loop() }, "adb-bridge").apply { isDaemon = true; start() }
    }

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
                        opened = AdbLink.open(h, ADB_PORT, priv, identity.publicKey) { set(Status.WAITING_APPROVAL) }
                        break
                    } catch (e: ConnectException) {
                        lastErr = e
                    }
                }
                val l = opened ?: throw lastErr ?: IOException("sin adbd")
                link = l
                val apk = context.applicationInfo.sourceDir
                l.startInjector("CLASSPATH='$apk' app_process / ${ShellInjector::class.java.name}")
                set(Status.READY)
                backoff = 2_000L
                l.awaitClosed()
                Log.w(TAG, "El inyector ADB se cerró; reconectando")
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
            try { Thread.sleep(backoff) } catch (_: InterruptedException) { break }
            backoff = (backoff * 2).coerceAtMost(30_000L)
        }
    }

    companion object {
        private const val TAG = "AdbBridge"
        const val ADB_PORT = 5555
    }
}

/** Una conexión ADB con un único stream `exec:` (protocolo de adb/protocol.txt, sin dependencias). */
private class AdbLink private constructor(private val socket: Socket) : Closeable {

    private class Msg(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = socket.getOutputStream()
    private val okay = Semaphore(0)
    private val ready = CountDownLatch(1)
    private val closed = CountDownLatch(1)
    @Volatile private var remoteId = 0

    fun writeLine(line: String) {
        if (closed.count == 0L) return
        synchronized(this) {
            // Control de flujo de ADB: un WRTE a la vez, el TV responde OKAY antes del siguiente.
            if (!okay.tryAcquire(1500, TimeUnit.MILLISECONDS)) return
            runCatching { write(A_WRTE, LOCAL_ID, remoteId, (line + "\n").toByteArray(Charsets.UTF_8)) }
                .onFailure { close() }
        }
    }

    fun startInjector(command: String) {
        socket.soTimeout = 0
        write(A_OPEN, LOCAL_ID, 0, "exec:$command\u0000".toByteArray(Charsets.UTF_8))
        Thread({ readLoop() }, "adb-read").apply { isDaemon = true; start() }
        val deadline = System.currentTimeMillis() + 20_000
        while (!ready.await(100, TimeUnit.MILLISECONDS)) {
            if (closed.count == 0L) throw IOException("El inyector terminó al arrancar")
            if (System.currentTimeMillis() > deadline) throw IOException("El inyector no respondió")
        }
    }

    fun awaitClosed() = closed.await()

    private fun readLoop() {
        val out = StringBuilder()
        try {
            while (true) {
                val m = read()
                when (m.cmd) {
                    A_OKAY -> { remoteId = m.arg0; okay.release() }
                    A_WRTE -> {
                        write(A_OKAY, LOCAL_ID, m.arg0, ByteArray(0))
                        out.append(String(m.data, Charsets.UTF_8))
                        if (out.contains("READY")) ready.countDown()
                        if (out.length > 4096) out.delete(0, out.length - 256)
                    }
                    A_CLSE -> break
                }
            }
        } catch (_: Exception) {
        } finally {
            close()
        }
    }

    private fun handshake(priv: PrivateKey, pub: RSAPublicKey, onApproval: () -> Unit) {
        write(A_CNXN, A_VERSION, MAX_DATA, "host::\u0000".toByteArray(Charsets.US_ASCII))
        var sentSignature = false
        var sentKey = false
        while (true) {
            val m = read()
            when {
                m.cmd == A_CNXN -> return
                m.cmd == A_AUTH && m.arg0 == AUTH_TOKEN -> when {
                    !sentSignature -> { write(A_AUTH, AUTH_SIGNATURE, 0, sign(priv, m.data)); sentSignature = true }
                    !sentKey -> {
                        // Llave nueva: el TV muestra "¿Permitir depuración?" y espera a la persona.
                        write(A_AUTH, AUTH_RSAPUBLICKEY, 0, adbPublicKey(pub))
                        sentKey = true
                        socket.soTimeout = 120_000
                        onApproval()
                    }
                    else -> throw IOException("El TV rechazó la llave ADB")
                }
            }
        }
    }

    private fun write(cmd: Int, arg0: Int, arg1: Int, data: ByteArray) {
        val header = ByteBuffer.allocate(24).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(cmd).putInt(arg0).putInt(arg1).putInt(data.size)
            .putInt(data.sumOf { it.toInt() and 0xFF }).putInt(cmd.inv())
            .array()
        synchronized(output) {
            output.write(header)
            output.write(data)
            output.flush()
        }
    }

    private fun read(): Msg {
        val h = ByteArray(24).also { input.readFully(it) }
        val b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN)
        val cmd = b.int
        val a0 = b.int
        val a1 = b.int
        val len = b.int
        if (len < 0 || len > MAX_DATA) throw IOException("Mensaje ADB inválido ($len bytes)")
        return Msg(cmd, a0, a1, ByteArray(len).also { input.readFully(it) })
    }

    override fun close() {
        closed.countDown()
        runCatching { socket.close() }
    }

    companion object {
        private const val A_CNXN = 0x4e584e43
        private const val A_AUTH = 0x48545541
        private const val A_OPEN = 0x4e45504f
        private const val A_OKAY = 0x59414b4f
        private const val A_CLSE = 0x45534c43
        private const val A_WRTE = 0x45545257
        private const val A_VERSION = 0x01000001
        private const val MAX_DATA = 256 * 1024
        private const val AUTH_TOKEN = 1
        private const val AUTH_SIGNATURE = 2
        private const val AUTH_RSAPUBLICKEY = 3
        private const val LOCAL_ID = 1

        private val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )

        fun open(host: String, port: Int, priv: PrivateKey, pub: RSAPublicKey, onApproval: () -> Unit): AdbLink {
            val s = Socket()
            s.tcpNoDelay = true
            s.connect(InetSocketAddress(host, port), 3_000)
            s.soTimeout = 10_000
            val link = AdbLink(s)
            try {
                link.handshake(priv, pub, onApproval)
            } catch (e: Exception) {
                link.close()
                throw e
            }
            return link
        }

        /** adbd firma con RSA PKCS#1 v1.5 tratando el token de 20 bytes como un digest SHA-1. */
        private fun sign(priv: PrivateKey, token: ByteArray): ByteArray =
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.ENCRYPT_MODE, priv)
                doFinal(SHA1_DIGEST_INFO + token)
            }

        /** Formato RSAPublicKey de mincrypt (n0inv, n y R² en palabras little-endian) + Base64 + nombre. */
        fun adbPublicKey(pub: RSAPublicKey): ByteArray {
            val words = 64 // 2048 bits
            val r32 = BigInteger.ONE.shiftLeft(32)
            var n = pub.modulus
            var rr = BigInteger.ONE.shiftLeft(words * 32).modPow(BigInteger.valueOf(2), n)
            val n0inv = n.mod(r32).modInverse(r32).negate()
            val buf = ByteBuffer.allocate(4 * (3 + 2 * words)).order(ByteOrder.LITTLE_ENDIAN)
            buf.putInt(words).putInt(n0inv.toInt())
            val nWords = IntArray(words)
            val rrWords = IntArray(words)
            for (i in 0 until words) {
                nWords[i] = n.mod(r32).toInt(); n = n.shiftRight(32)
                rrWords[i] = rr.mod(r32).toInt(); rr = rr.shiftRight(32)
            }
            nWords.forEach { buf.putInt(it) }
            rrWords.forEach { buf.putInt(it) }
            buf.putInt(pub.publicExponent.toInt())
            val b64 = Base64.encodeToString(buf.array(), Base64.NO_WRAP)
            return "$b64 david-launcher-tv@tv\u0000".toByteArray(Charsets.US_ASCII)
        }
    }
}

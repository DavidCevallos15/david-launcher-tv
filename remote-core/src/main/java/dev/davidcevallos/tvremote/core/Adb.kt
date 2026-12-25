package dev.davidcevallos.tvremote.core

import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.PrivateKey
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher

/** El TV no conoce esta llave y nadie pidió mostrar el aviso "¿Permitir depuración?". */
class AdbUnauthorizedException : IOException("El TV todavía no autorizó esta conexión")

/** Una conexión ADB con un stream `exec:` a la vez (protocolo de adb/protocol.txt, sin dependencias). */
class AdbLink private constructor(private val socket: Socket) : Closeable {

    private class Msg(val cmd: Int, val arg0: Int, val arg1: Int, val data: ByteArray)

    private val input = DataInputStream(BufferedInputStream(socket.getInputStream()))
    private val output = socket.getOutputStream()
    private val okay = Semaphore(0)
    private val ready = CountDownLatch(1)
    private val closed = CountDownLatch(1)
    @Volatile private var remoteId = 0
    private var localId = LOCAL_ID
    private var peerMaxData = 4096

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

    /**
     * Ejecuta [command] como shell y devuelve lo que imprime; si hay [stdin], se lo envía entero.
     * Bloquea hasta que el comando termina. No mezclar con [startInjector] en la misma conexión.
     */
    fun exec(command: String, stdin: InputStream? = null, onSent: (Long) -> Unit = {}): String {
        socket.soTimeout = EXEC_TIMEOUT_MS
        val id = ++localId
        write(A_OPEN, id, 0, "exec:$command\u0000".toByteArray(Charsets.UTF_8))
        val out = ByteArrayOutputStream()
        val chunk = ByteArray(peerMaxData)
        var sent = 0L
        while (true) {
            val m = read()
            if (m.arg1 != id) continue // cierre tardío de un comando anterior
            when (m.cmd) {
                A_OKAY -> {
                    val n = stdin?.read(chunk) ?: -1
                    if (n > 0) {
                        write(A_WRTE, id, m.arg0, chunk.copyOf(n))
                        sent += n
                        onSent(sent)
                    }
                }
                A_WRTE -> {
                    out.write(m.data)
                    write(A_OKAY, id, m.arg0, ByteArray(0))
                }
                A_CLSE -> return out.toString("UTF-8").trim()
            }
        }
    }

    private fun readLoop() {
        val out = StringBuilder()
        try {
            while (true) {
                val m = read()
                if (m.arg1 != LOCAL_ID) continue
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

    private fun handshake(priv: PrivateKey, pub: RSAPublicKey, onApproval: (() -> Unit)?) {
        write(A_CNXN, A_VERSION, MAX_DATA, "host::\u0000".toByteArray(Charsets.US_ASCII))
        var sentSignature = false
        var sentKey = false
        while (true) {
            val m = read()
            when {
                m.cmd == A_CNXN -> { peerMaxData = m.arg1.coerceIn(4096, MAX_DATA); return }
                m.cmd == A_AUTH && m.arg0 == AUTH_TOKEN -> when {
                    !sentSignature -> { write(A_AUTH, AUTH_SIGNATURE, 0, sign(priv, m.data)); sentSignature = true }
                    onApproval == null -> throw AdbUnauthorizedException()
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
        private const val EXEC_TIMEOUT_MS = 180_000
        const val PORT = 5555

        private val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )

        /** Permisos del launcher [pkg] para mantener activo su control y abrir apps con otra delante (los concede el shell). */
        fun grantControl(pkg: String) =
            "pm grant $pkg android.permission.WRITE_SECURE_SETTINGS; appops set $pkg SYSTEM_ALERT_WINDOW allow"

        /** Con [onApproval] null nunca se muestra el aviso en el TV: si no conoce la llave, [AdbUnauthorizedException]. */
        fun open(host: String, port: Int, priv: PrivateKey, pub: RSAPublicKey, onApproval: (() -> Unit)?): AdbLink {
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
            val b64 = encodeBase64(buf.array())
            return "$b64 david-launcher-tv@tv\u0000".toByteArray(Charsets.US_ASCII)
        }
    }
}

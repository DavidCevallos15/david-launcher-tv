package dev.davidcevallos.launchertv

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.Socket
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Implementación mínima de servidor WebSocket (RFC 6455) en Kotlin puro (cero dependencias).
 * Soporta handshake HTTP Upgrade, tramas de texto enmascaradas de clientes, Ping/Pong y cierre limpio.
 */
class WebSocketConn private constructor(
    private val socket: Socket,
    private val input: BufferedInputStream,
    private val output: OutputStream,
) {
    private val closed = AtomicBoolean(false)

    /** Bucle bloqueante que lee mensajes de texto hasta que el cliente cierra o falla el socket. */
    fun readLoop(onMessage: (String) -> Unit, onClose: () -> Unit) {
        try {
            // El cliente envía un ping cada 20 s; si Safari se suspende, el socket zombi libera su hilo a los 45 s.
            socket.soTimeout = 45_000
            while (!closed.get()) {
                val frame = readFrame() ?: break
                when (frame.opcode) {
                    OP_TEXT -> onMessage(String(frame.payload, Charsets.UTF_8))
                    OP_PING -> sendFrame(OP_PONG, frame.payload)
                    OP_CLOSE -> {
                        sendFrame(OP_CLOSE, ByteArray(0))
                        break
                    }
                }
            }
        } catch (_: Exception) {
            // Cliente desconectado
        } finally {
            close()
            onClose()
        }
    }

    fun sendText(text: String) {
        if (closed.get()) return
        runCatching { sendFrame(OP_TEXT, text.toByteArray(Charsets.UTF_8)) }
            .onFailure { close() }
    }

    fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { socket.close() }
        }
    }

    private data class Frame(val opcode: Int, val payload: ByteArray)

    private fun readFrame(): Frame? {
        val b0 = input.read()
        if (b0 < 0) return null
        val b1 = input.read()
        if (b1 < 0) return null

        val opcode = b0 and 0x0F
        val masked = (b1 and 0x80) != 0
        var length = (b1 and 0x7F).toLong()
        if (length == 126L) {
            length = ((readByte() shl 8) or readByte()).toLong()
        } else if (length == 127L) {
            length = 0L
            repeat(8) { length = (length shl 8) or readByte().toLong() }
        }
        if (length < 0L || length > MAX_PAYLOAD) throw IllegalStateException("Trama WebSocket demasiado grande: $length")

        val maskKey = if (masked) ByteArray(4) { readByte().toByte() } else null
        val payload = ByteArray(length.toInt())
        var offset = 0
        while (offset < payload.size) {
            val n = input.read(payload, offset, payload.size - offset)
            if (n < 0) throw EOFException("Trama WebSocket truncada")
            offset += n
        }
        if (maskKey != null) {
            for (i in payload.indices) {
                payload[i] = (payload[i].toInt() xor maskKey[i and 3].toInt()).toByte()
            }
        }
        return Frame(opcode, payload)
    }

    private fun readByte(): Int {
        val b = input.read()
        if (b < 0) throw EOFException("Fin inesperado del stream WebSocket")
        return b
    }

    private fun sendFrame(opcode: Int, payload: ByteArray) {
        val out = ByteArrayOutputStream(payload.size + 10)
        out.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len < 126 -> out.write(len)
            len <= 0xFFFF -> {
                out.write(126)
                out.write((len ushr 8) and 0xFF)
                out.write(len and 0xFF)
            }
            else -> {
                out.write(127)
                val l = len.toLong()
                for (shift in 56 downTo 0 step 8) out.write(((l ushr shift) and 0xFF).toInt())
            }
        }
        out.write(payload)
        val bytes = out.toByteArray()
        synchronized(output) {
            output.write(bytes)
            output.flush()
        }
    }

    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"
        private const val OP_TEXT = 0x1
        private const val OP_CLOSE = 0x8
        private const val OP_PING = 0x9
        private const val OP_PONG = 0xA
        private const val MAX_PAYLOAD = 64L * 1024

        /** Completa el handshake RFC 6455; devuelve null si faltan cabeceras válidas. */
        fun accept(
            headers: Map<String, String>,
            socket: Socket,
            input: BufferedInputStream,
            output: OutputStream,
        ): WebSocketConn? {
            val key = headers["sec-websocket-key"]?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            val acceptHash = MessageDigest.getInstance("SHA-1")
                .digest((key + WS_GUID).toByteArray(Charsets.US_ASCII))
            val acceptValue = Base64.encodeToString(acceptHash, Base64.NO_WRAP)
            val handshake = buildString {
                append("HTTP/1.1 101 Switching Protocols\r\n")
                append("Upgrade: websocket\r\n")
                append("Connection: Upgrade\r\n")
                append("Sec-WebSocket-Accept: $acceptValue\r\n\r\n")
            }
            synchronized(output) {
                output.write(handshake.toByteArray(Charsets.US_ASCII))
                output.flush()
            }
            return WebSocketConn(socket, input, output)
        }
    }
}

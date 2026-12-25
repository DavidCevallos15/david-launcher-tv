package dev.davidcevallos.tvremote.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.net.ServerSocket
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.Signature
import java.util.Base64
import kotlin.concurrent.thread
import kotlin.random.Random

/** Cliente ADB contra un adbd mínimo: autorización, envío de un APK en trozos y salida del comando. */
class AdbLinkTest {

    private val me = SoftwareIdentity.generate()
    private val key = me.keyManager.getPrivateKey("atvremote")

    private class FakeAdbd(private val knowsKey: Boolean, private val expectBytes: Int) : AutoCloseable {
        private val server = ServerSocket(0)
        val port = server.localPort
        val received = ByteArrayOutputStream()
        @Volatile var command = ""
        @Volatile var signature: ByteArray? = null
        @Volatile var publicKey: ByteArray? = null
        val token = Random.nextBytes(20)

        init {
            thread(isDaemon = true) {
                runCatching {
                    server.accept().use { s ->
                        val input = DataInputStream(s.getInputStream())
                        fun send(cmd: String, a0: Int, a1: Int, data: ByteArray = ByteArray(0)) {
                            val c = ByteBuffer.wrap(cmd.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).int
                            s.getOutputStream().write(
                                ByteBuffer.allocate(24 + data.size).order(ByteOrder.LITTLE_ENDIAN)
                                    .putInt(c).putInt(a0).putInt(a1).putInt(data.size).putInt(0).putInt(c.inv()).put(data).array(),
                            )
                        }
                        while (true) {
                            val b = ByteBuffer.wrap(ByteArray(24).also { input.readFully(it) }).order(ByteOrder.LITTLE_ENDIAN)
                            val cmd = ByteArray(4).also { b.get(it) }.toString(Charsets.US_ASCII)
                            val a0 = b.int
                            b.int
                            val data = ByteArray(b.int).also { input.readFully(it) }
                            when (cmd) {
                                "CNXN" -> send("AUTH", 1, 0, token)
                                "AUTH" -> {
                                    if (a0 == 2) signature = data else publicKey = data
                                    if (knowsKey || a0 == 3) send("CNXN", 0x01000001, 4096) else send("AUTH", 1, 0, token)
                                }
                                "OPEN" -> {
                                    command = data.toString(Charsets.UTF_8)
                                    send("CLSE", 9, 999) // resto de otro stream: debe ignorarse
                                    send("OKAY", 7, a0)
                                    if (expectBytes == 0) { send("WRTE", 7, a0, "hola\n".toByteArray()); send("CLSE", 7, a0) }
                                }
                                "WRTE" -> {
                                    assertTrue("respeta el máximo del TV", data.size <= 4096)
                                    received.write(data)
                                    send("OKAY", 7, a0)
                                    if (received.size() == expectBytes) { send("WRTE", 7, a0, "Success\n".toByteArray()); send("CLSE", 7, a0) }
                                }
                            }
                        }
                    }
                }
            }
        }

        override fun close() = server.close()
    }

    @Test(timeout = 20_000) fun streamsApkAndReadsResult() {
        val apk = Random.nextBytes(50_001)
        FakeAdbd(knowsKey = true, expectBytes = apk.size).use { tv ->
            var progress = 0L
            AdbLink.open("127.0.0.1", tv.port, key, me.publicKey, null).use { link ->
                assertEquals("Success", link.exec("cmd package install -r -S ${apk.size}", apk.inputStream()) { progress = it })
            }
            assertArrayEquals(apk, tv.received.toByteArray())
            assertEquals(apk.size.toLong(), progress)
            assertEquals("exec:cmd package install -r -S ${apk.size}\u0000", tv.command)
            // adbd trata el token como un digest SHA-1 ya calculado
            val ok = Signature.getInstance("NONEwithRSA").run {
                initVerify(me.publicKey)
                update(byteArrayOf(0x30, 0x21, 0x30, 9, 6, 5, 0x2b, 0x0e, 3, 2, 0x1a, 5, 0, 4, 0x14) + tv.token)
                verify(tv.signature)
            }
            assertTrue("firma válida", ok)
        }
    }

    @Test(timeout = 20_000) fun neverPromptsUnlessAsked() {
        FakeAdbd(knowsKey = false, expectBytes = 0).use { tv ->
            assertThrows(AdbUnauthorizedException::class.java) { AdbLink.open("127.0.0.1", tv.port, key, me.publicKey, null) }
            assertEquals("no debe enviar la llave: eso abre el aviso en el TV", null, tv.publicKey)
        }
        FakeAdbd(knowsKey = false, expectBytes = 0).use { tv ->
            var asked = false
            AdbLink.open("127.0.0.1", tv.port, key, me.publicKey) { asked = true }.use { assertEquals("hola", it.exec("echo hola")) }
            assertTrue(asked)
            val raw = Base64.getDecoder().decode(tv.publicKey!!.toString(Charsets.US_ASCII).substringBefore(' '))
            assertEquals(524, raw.size) // struct RSAPublicKey de mincrypt para 2048 bits
        }
    }
}

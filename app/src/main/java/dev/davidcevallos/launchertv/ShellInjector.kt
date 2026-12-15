package dev.davidcevallos.launchertv

import android.os.SystemClock
import android.util.Base64
import android.view.InputDevice
import android.view.InputEvent
import android.view.KeyCharacterMap
import android.view.KeyEvent
import java.text.Normalizer

/**
 * Proceso aparte que ADB arranca como usuario shell (que sí tiene INJECT_EVENTS):
 *   CLASSPATH=<esta APK> app_process / dev.davidcevallos.launchertv.ShellInjector
 * Lee órdenes por stdin, una por línea, e inyecta teclas en cualquier app con latencia de milisegundos
 * (`input keyevent` tarda ~1,3 s por tecla en este TV porque arranca una VM cada vez).
 *
 *   k <keycode> <0=down|1=up|2=pulsación>
 *   t <texto en Base64 UTF-8>
 */
object ShellInjector {

    @JvmStatic
    fun main(args: Array<String>) {
        val imClass = Class.forName("android.hardware.input.InputManager")
        val im = imClass.getDeclaredMethod("getInstance").invoke(null)
        val inject = imClass.getMethod("injectInputEvent", InputEvent::class.java, Int::class.javaPrimitiveType)
        val kcm = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)

        fun send(ev: InputEvent) = inject.invoke(im, ev, 0 /* INJECT_INPUT_EVENT_MODE_ASYNC */)

        fun key(code: Int, action: Int, downTime: Long) {
            val now = SystemClock.uptimeMillis()
            send(KeyEvent(downTime, now, action, code, 0, 0, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD))
        }

        fun text(value: String) {
            for (ch in value) {
                // Android 11 rechaza ACTION_MULTIPLE inyectado y el Virtual.kcm del TV no tiene teclas
                // muertas: ñ/á salen sin tilde (el texto exacto va por accesibilidad, ver RemoteBridgeService).
                val events = kcm.getEvents(charArrayOf(ch))
                    ?: Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).firstOrNull()
                        ?.let { kcm.getEvents(charArrayOf(it)) }
                events?.forEach { e -> send(KeyEvent.changeTimeRepeat(e, SystemClock.uptimeMillis(), 0)) }
            }
        }

        println("READY")
        System.out.flush()
        var downAt = 0L
        val reader = System.`in`.bufferedReader()
        while (true) {
            val line = reader.readLine() ?: break
            runCatching {
                val parts = line.trim().split(' ', limit = 3)
                when (parts[0]) {
                    "k" -> {
                        val code = parts[1].toInt()
                        when (parts.getOrNull(2)?.toInt() ?: 2) {
                            0 -> { downAt = SystemClock.uptimeMillis(); key(code, KeyEvent.ACTION_DOWN, downAt) }
                            1 -> key(code, KeyEvent.ACTION_UP, downAt)
                            else -> {
                                val t = SystemClock.uptimeMillis()
                                key(code, KeyEvent.ACTION_DOWN, t)
                                key(code, KeyEvent.ACTION_UP, t)
                            }
                        }
                    }
                    "t" -> text(String(Base64.decode(parts[1], Base64.NO_WRAP), Charsets.UTF_8))
                    // El shell no sufre el bloqueo de abrir actividades desde segundo plano.
                    "a" -> ProcessBuilder("am", "start", "-n", parts[1]).redirectErrorStream(true).start()
                    "ping" -> { println("pong"); System.out.flush() }
                }
            }.onFailure { System.err.println("ShellInjector: ${it.message}") }
        }
    }
}

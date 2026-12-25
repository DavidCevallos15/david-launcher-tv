package dev.davidcevallos.launchertv

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.davidcevallos.tvremote.core.Keys

/**
 * Plan B sin ADB: Atrás/Inicio por acción global y flechas/OK moviendo el foco de accesibilidad.
 * Funciona en apps con vistas Android (Ajustes, launcher, la mayoría de menús); los reproductores
 * que dibujan su propia UI (YouTube/Netflix en pantalla completa) pueden ignorarlo: ahí usa ADB local.
 *
 * Mientras el control desde el celular esté encendido, el launcher lo mantiene activo solo ([ensureEnabled]).
 */
class RemoteAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        RemoteBridgeService.instance?.onControlModeChanged()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        // Al actualizar o reiniciar, el sistema puede conectar el servicio nuevo antes de soltar el viejo.
        if (instance === this) instance = null
        RemoteBridgeService.instance?.onControlModeChanged()
        // Con el celular ya conectado nadie más lo reactivaría. Si se apagó el control, ensureEnabled no hace nada.
        val app = applicationContext
        main.postDelayed({ ensureEnabled(app) }, 1_000L)
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** true si la tecla se atendió. */
    fun handleKey(code: Int): Boolean = when (code) {
        Keys.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        Keys.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        Keys.POWER -> Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
        Keys.DPAD_UP -> realDpad(GLOBAL_ACTION_DPAD_UP) || moveFocus(View.FOCUS_UP)
        Keys.DPAD_DOWN -> realDpad(GLOBAL_ACTION_DPAD_DOWN) || moveFocus(View.FOCUS_DOWN)
        Keys.DPAD_LEFT -> realDpad(GLOBAL_ACTION_DPAD_LEFT) || moveFocus(View.FOCUS_LEFT)
        Keys.DPAD_RIGHT -> realDpad(GLOBAL_ACTION_DPAD_RIGHT) || moveFocus(View.FOCUS_RIGHT)
        Keys.DPAD_CENTER, Keys.ENTER -> realDpad(GLOBAL_ACTION_DPAD_CENTER) || click()
        else -> false
    }

    /** Android 13+ deja enviar flechas de verdad: funcionan también dentro de YouTube o Netflix. */
    private fun realDpad(action: Int): Boolean = Build.VERSION.SDK_INT >= 33 && performGlobalAction(action)

    fun setText(value: String, submit: Boolean): Boolean {
        val node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable } ?: return false
        val args = Bundle().apply {
            // Añade al final, como al teclear (SET_TEXT reemplaza el campo entero).
            val hint = android.os.Build.VERSION.SDK_INT >= 26 && node.isShowingHintText
            val current = if (hint) "" else node.text?.toString().orEmpty()
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, current + value)
        }
        val ok = node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        if (submit && android.os.Build.VERSION.SDK_INT >= 30) {
            node.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        }
        return ok
    }

    private fun moveFocus(direction: Int): Boolean {
        val current = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        val next = current?.focusSearch(direction) ?: if (current == null) firstFocusable(rootInActiveWindow) else null
        return next?.performAction(AccessibilityNodeInfo.ACTION_FOCUS) == true
    }

    private fun click(): Boolean {
        var node = findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        while (node != null && !node.isClickable) node = node.parent
        return node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
    }

    private fun firstFocusable(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        if (root.isFocusable && root.isVisibleToUser) return root
        for (i in 0 until root.childCount) firstFocusable(root.getChild(i))?.let { return it }
        return null
    }

    companion object {
        @Volatile var instance: RemoteAccessibilityService? = null; private set

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            return flat.split(':').any { it.startsWith(context.packageName + "/") }
        }

        private val main = Handler(Looper.getMainLooper())

        /** El permiso lo concede el shell una vez, por ADB local o al instalar desde el celular. */
        fun canSelfEnable(context: Context): Boolean =
            context.checkCallingOrSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        /**
         * Lo activa si está apagado y lo revive si Ajustes lo muestra encendido pero el sistema no lo arrancó
         * (pasa al actualizar la app o si el TV mató el proceso): hay que apagarlo y volverlo a encender.
         */
        fun ensureEnabled(context: Context) {
            val app = context.applicationContext
            if (instance != null || !canSelfEnable(app) || !LauncherPrefs(app).webRemoteEnabled) return
            if (!isEnabled(app)) return write(app, true)
            // Encendido pero quizá todavía arrancando: se le da un margen antes de darlo por muerto.
            main.postDelayed({
                if (instance == null && isEnabled(app)) {
                    write(app, false)
                    main.postDelayed({ ensureEnabled(app) }, 1_000L)
                }
            }, 3_000L)
        }

        /** Al apagar el control. Solo si luego puede volver a encenderse solo; si no, habría que ir a Ajustes otra vez. */
        fun turnOff(context: Context) {
            if (Build.VERSION.SDK_INT >= 24 && canSelfEnable(context)) instance?.disableSelf()
        }

        /** Conserva los demás servicios de accesibilidad del TV (TalkBack, etc.). */
        private fun write(context: Context, on: Boolean) {
            val cr = context.contentResolver
            val others = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').filter { it.isNotEmpty() && !it.startsWith(context.packageName + "/") }
            val me = ComponentName(context, RemoteAccessibilityService::class.java).flattenToString()
            runCatching {
                Settings.Secure.putString(
                    cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, (if (on) others + me else others).joinToString(":"),
                )
                if (on) Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            }.onFailure { Log.w("RemoteAccessibility", "El TV no dejó cambiar la accesibilidad", it) }
        }
    }
}

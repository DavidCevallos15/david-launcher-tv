package dev.davidcevallos.launchertv

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import dev.davidcevallos.tvremote.core.Keys

/**
 * Plan B sin ADB: Atrás/Inicio por acción global y flechas/OK moviendo el foco de accesibilidad.
 * Funciona en apps con vistas Android (Ajustes, launcher, la mayoría de menús); los reproductores
 * que dibujan su propia UI (YouTube/Netflix en pantalla completa) pueden ignorarlo: ahí usa ADB local.
 */
class RemoteAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        RemoteBridgeService.instance?.onControlModeChanged()
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        instance = null
        RemoteBridgeService.instance?.onControlModeChanged()
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    /** true si la tecla se atendió. */
    fun handleKey(code: Int): Boolean = when (code) {
        Keys.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        Keys.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
        Keys.DPAD_UP -> moveFocus(View.FOCUS_UP)
        Keys.DPAD_DOWN -> moveFocus(View.FOCUS_DOWN)
        Keys.DPAD_LEFT -> moveFocus(View.FOCUS_LEFT)
        Keys.DPAD_RIGHT -> moveFocus(View.FOCUS_RIGHT)
        Keys.DPAD_CENTER, Keys.ENTER -> click()
        else -> false
    }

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
    }
}

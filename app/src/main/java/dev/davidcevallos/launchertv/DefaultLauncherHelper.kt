package dev.davidcevallos.launchertv

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings

/**
 * Consulta si David Launcher TV es el inicio predeterminado del televisor y abre la pantalla de
 * ajustes adecuada con cascada de fallbacks para fabricantes que ocultan HOME_SETTINGS (como TCL).
 */
object DefaultLauncherHelper {

    sealed class DefaultStatus {
        data object IsDefault : DefaultStatus()
        data object NoDefaultYet : DefaultStatus()
        data class OtherDefault(val packageName: String, val label: String) : DefaultStatus()
    }

    enum class OpenedScreen { HOME_SETTINGS, DEFAULT_APPS, GENERAL_SETTINGS, NONE }

    /** Determina qué aplicación de inicio está activa actualmente en el televisor. */
    fun status(context: Context): DefaultStatus {
        val pm = context.packageManager
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching { pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY) }.getOrNull()
            ?: return DefaultStatus.NoDefaultYet
        val pkg = resolved.activityInfo?.packageName ?: return DefaultStatus.NoDefaultYet
        if (pkg == context.packageName) return DefaultStatus.IsDefault
        if (pkg == "android" || pkg.contains("resolver", ignoreCase = true)) return DefaultStatus.NoDefaultYet
        val label = runCatching { resolved.loadLabel(pm).toString() }.getOrDefault(pkg)
        return DefaultStatus.OtherDefault(pkg, label)
    }

    /**
     * Intenta abrir los ajustes de launcher predeterminado en orden de especificidad:
     * 1. ACTION_HOME_SETTINGS
     * 2. ACTION_MANAGE_DEFAULT_APPS_SETTINGS (API 24+)
     * 3. ACTION_SETTINGS
     */
    fun openHomeSettings(activity: Activity): OpenedScreen {
        if (tryStart(activity, Intent(Settings.ACTION_HOME_SETTINGS))) {
            return OpenedScreen.HOME_SETTINGS
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            tryStart(activity, Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        ) {
            return OpenedScreen.DEFAULT_APPS
        }
        if (tryStart(activity, Intent(Settings.ACTION_SETTINGS))) {
            return OpenedScreen.GENERAL_SETTINGS
        }
        return OpenedScreen.NONE
    }

    fun openGeneralSettings(activity: Activity): Boolean =
        tryStart(activity, Intent(Settings.ACTION_SETTINGS))

    private fun tryStart(activity: Activity, intent: Intent): Boolean {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val resolvable = runCatching { activity.packageManager.resolveActivity(intent, 0) != null }.getOrDefault(false)
        if (!resolvable) return false
        return try {
            activity.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}

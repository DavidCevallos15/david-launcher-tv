package dev.davidcevallos.launchertv

import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.widget.Toast

/**
 * Resultado de intentar abrir una aplicación en el TV.
 */
sealed class LaunchResult {
    data object Launched : LaunchResult()
    data class NotInstalled(val packageName: String, val label: String) : LaunchResult()
    data class Failed(val packageName: String, val label: String, val reason: String) : LaunchResult()
}

/**
 * Resuelve y lanza aplicaciones de forma robusta en Android TV 5–14 (incluyendo Android 11+ con
 * visibilidad de paquetes). Resuelve Leanback primero, luego lanzador estándar, consulta actividades
 * explícitas como respaldo y ofrece Play Store + feedback visible si la app no está instalada.
 */
object AppLauncher {

    private const val TAG = "AppLauncher"

    /**
     * Resuelve el mejor [Intent] de arranque para [packageName] en tiempo real.
     * Orden: Leanback API → consulta explícita Leanback → Launcher API → consulta explícita Launcher.
     */
    fun resolveLaunchIntent(context: Context, packageName: String): Intent? {
        val pm = context.packageManager

        pm.getLeanbackLaunchIntentForPackage(packageName)
            ?.takeIf { isResolvable(pm, it) }
            ?.let { return normalize(it) }

        queryExplicitMain(pm, packageName, Intent.CATEGORY_LEANBACK_LAUNCHER)
            ?.let { return normalize(it) }

        pm.getLaunchIntentForPackage(packageName)
            ?.takeIf { isResolvable(pm, it) }
            ?.let { return normalize(it) }

        queryExplicitMain(pm, packageName, Intent.CATEGORY_LAUNCHER)
            ?.let { return normalize(it) }

        return null
    }

    /**
     * Lanza [packageName] resolviendo el intent en el momento del clic.
     * Si no está instalada o falla, muestra un diálogo/feedback visible con opción a Play Store.
     */
    fun launch(
        activity: Activity,
        packageName: String,
        label: String,
        onUnpin: (() -> Unit)? = null,
    ): LaunchResult {
        val intent = resolveLaunchIntent(activity, packageName)
        if (intent == null) {
            Log.w(TAG, "No se encontró intent lanzable para $packageName ($label)")
            showMissingAppDialog(activity, packageName, label, onUnpin)
            return LaunchResult.NotInstalled(packageName, label)
        }
        return try {
            activity.startActivity(intent)
            LaunchResult.Launched
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "ActivityNotFoundException al abrir $packageName", e)
            showMissingAppDialog(activity, packageName, label, onUnpin)
            LaunchResult.NotInstalled(packageName, label)
        } catch (e: SecurityException) {
            Log.w(TAG, "SecurityException al abrir $packageName", e)
            showLaunchError(activity, packageName, label, e.message ?: "Permiso denegado")
            LaunchResult.Failed(packageName, label, e.message ?: "SecurityException")
        } catch (e: Exception) {
            Log.w(TAG, "Error inesperado al abrir $packageName", e)
            showLaunchError(activity, packageName, label, e.message ?: "Error al abrir")
            LaunchResult.Failed(packageName, label, e.message ?: "Exception")
        }
    }

    /**
     * Lanza [packageName] desde un [Context] sin UI (por ejemplo, el servidor HTTP local de TV Remote).
     */
    fun launchFromService(context: Context, packageName: String): Boolean {
        val intent = resolveLaunchIntent(context, packageName) ?: return false
        val adb = RemoteBridgeService.instance?.adb
        val component = intent.component
        if (adb != null && adb.isReady && component != null && !RemoteBridgeService.canOpenFromBackground(context)) {
            adb.startActivity(component.flattenToShortString())
            return true
        }
        return try {
            context.startActivity(intent)
            true
        } catch (e: Exception) {
            Log.w(TAG, "Error al lanzar $packageName desde servicio", e)
            false
        }
    }

    /** Intenta abrir la ficha de [packageName] en Google Play Store (market:// o fallback https://). */
    fun openPlayStore(activity: Activity, packageName: String): Boolean {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (tryStart(activity, market)) return true

        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (tryStart(activity, web)) return true

        Toast.makeText(activity, R.string.play_store_unavailable, Toast.LENGTH_LONG).show()
        return false
    }

    /** Indica si existe una tienda compatible con market:// en este televisor. */
    fun hasPlayStore(context: Context): Boolean {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.android.vending"))
        return isResolvable(context.packageManager, market)
    }

    private fun queryExplicitMain(pm: PackageManager, packageName: String, category: String): Intent? {
        val query = Intent(Intent.ACTION_MAIN)
            .setPackage(packageName)
            .addCategory(category)
        val matches = runCatching { pm.queryIntentActivities(query, 0) }.getOrNull().orEmpty()
        val info = matches.firstOrNull { it.activityInfo?.exported != false } ?: return null
        val ai = info.activityInfo
        return Intent.makeMainActivity(ComponentName(ai.packageName, ai.name))
            .addCategory(category)
    }

    private fun normalize(intent: Intent): Intent = intent.apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    }

    private fun isResolvable(pm: PackageManager, intent: Intent): Boolean =
        runCatching { pm.resolveActivity(intent, 0) != null }.getOrDefault(false)

    private fun tryStart(activity: Activity, intent: Intent): Boolean = try {
        activity.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    private fun showMissingAppDialog(
        activity: Activity,
        packageName: String,
        label: String,
        onUnpin: (() -> Unit)?,
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        val builder = AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.app_not_installed_title, label))
            .setMessage(activity.getString(R.string.app_not_installed_msg, packageName))
            .setNegativeButton(android.R.string.cancel, null)
        if (hasPlayStore(activity)) {
            builder.setPositiveButton(R.string.open_play_store) { _, _ -> openPlayStore(activity, packageName) }
        }
        if (onUnpin != null) {
            builder.setNeutralButton(R.string.remove_from_home) { _, _ -> onUnpin() }
        }
        builder.show()
    }

    private fun showLaunchError(activity: Activity, packageName: String, label: String, reason: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        AlertDialog.Builder(activity)
            .setTitle(activity.getString(R.string.cannot_open_title, label))
            .setMessage(activity.getString(R.string.cannot_open_detail, reason, packageName))
            .setPositiveButton(R.string.open_play_store) { _, _ -> openPlayStore(activity, packageName) }
            .setNegativeButton(android.R.string.ok, null)
            .show()
    }
}

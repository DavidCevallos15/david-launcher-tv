package dev.davidcevallos.launchertv

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * "Conectar celular": abrirla ya enciende el control y muestra QR + PIN, sin pasos previos.
 * También pide aquí (y solo aquí) el permiso para que funcionen todos los botones en cualquier app,
 * y permite revocar los dispositivos vinculados o apagar el control.
 */
class WebRemoteActivity : BaseActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var prefs: LauncherPrefs
    private lateinit var tokenStore: WebRemoteTokenStore
    private lateinit var qrView: ImageView
    private lateinit var pinView: TextView
    private lateinit var urlView: TextView
    private lateinit var bridgeStatus: TextView
    private lateinit var actionsBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_web_remote)
        prefs = LauncherPrefs(this)
        tokenStore = WebRemoteTokenStore(this)

        qrView = findViewById(R.id.webRemoteQr)
        pinView = findViewById(R.id.webRemotePin)
        urlView = findViewById(R.id.webRemoteUrl)
        bridgeStatus = findViewById(R.id.bridgeStatus)
        actionsBox = findViewById(R.id.webRemoteActions)

        stylePanel(findViewById(R.id.qrCard))
        stylePanel(findViewById(R.id.infoCard))
        showWallpaperBackdrop(findViewById(R.id.backdrop), io, main)

        prefs.webRemoteEnabled = true
        RemoteBridgeService.startIfEnabled(this)
    }

    // También al volver del ajuste de permiso del sistema.
    override fun onResume() {
        super.onResume()
        resumed = true
        render()
    }

    override fun onPause() {
        resumed = false
        // Si el aviso no llegó a salir (p. ej. fuiste a activar la depuración), se pide otra vez al volver.
        if (RemoteBridgeService.instance?.adb?.cancelApproval() == true) askedApproval = false
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        super.onDestroy()
    }

    private fun stylePanel(v: View) {
        v.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0xCC0B1020.toInt(), 0xE6060914.toInt()),
        ).apply {
            cornerRadius = dpi(24f).toFloat()
            setStroke(dpi(1f), 0x40FFFFFF)
        }
    }

    private fun render() {
        actionsBox.removeAllViews()
        val svc = RemoteBridgeService.instance
        if (svc == null || svc.currentPin().isEmpty()) { // el servicio arranca justo después de esta pantalla
            bridgeStatus.setText(R.string.web_remote_starting)
            main.postDelayed({ if (!isFinishing && !isDestroyed) render() }, 300L)
            return
        }
        if (resumed && !askedApproval) { // una vez por visita: si dices que no, el aviso no vuelve a salir solo
            askedApproval = true
            svc.adb.requestApproval()
        }

        val a11y = RemoteAccessibilityService.instance != null
        val full = allButtonsWork(svc)
        if (!full) {
            addRow(R.string.web_remote_allow_all, "OK", Theme.accent(this)) { svc.adb.requestApproval() }
            if (!a11y) {
                addRow(R.string.web_remote_a11y, "OK", Theme.accent(this)) {
                    // Encendida pero sin arrancar: hay que apagarla y volverla a encender a mano.
                    if (RemoteAccessibilityService.isEnabled(this)) {
                        Toast.makeText(this, R.string.web_remote_a11y_stuck, Toast.LENGTH_LONG).show()
                    }
                    open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                }
            }
            if (!RemoteBridgeService.canOpenFromBackground(this)) {
                addRow(R.string.web_remote_allow_open, "OK", Theme.accent(this)) {
                    open(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                }
            }
        }
        addRow(R.string.upload_new_pin, "OK", MUTED) {
            svc.regeneratePin()
            refreshQr(svc)
        }
        addRow(getString(R.string.web_remote_revoke, tokenStore.deviceCount()), "OK", 0xFFF87171.toInt()) {
            tokenStore.revokeAll()
            Toast.makeText(this, R.string.web_remote_revoked, Toast.LENGTH_SHORT).show()
            render()
        }
        addRow(R.string.web_remote_turn_off, "OK", MUTED) {
            prefs.webRemoteEnabled = false
            RemoteBridgeService.stop(this)
            finish()
        }
        addRow(R.string.default_launcher_back, "OK", MUTED) { finish() }

        refreshQr(svc)
        shownState = full to a11y
        main.removeCallbacks(stateWatcher)
        main.post(stateWatcher)
        // Con todo activo el foco va a "Volver": un OK de más no debe cambiar el PIN ni apagar nada.
        actionsBox.getChildAt(if (full) actionsBox.childCount - 1 else 0).requestFocus()
    }

    /** Desde Android 13 la accesibilidad envía flechas de verdad, así que basta sin ADB. */
    private fun allButtonsWork(svc: RemoteBridgeService): Boolean = svc.adb.isReady || svc.isBridgeConnected() ||
        (RemoteAccessibilityService.instance != null && Build.VERSION.SDK_INT >= 33)

    private fun addRow(label: Int, hint: String, color: Int, onClick: () -> Unit) = addRow(getString(label), hint, color, onClick)

    private fun addRow(label: String, hint: String, color: Int, onClick: () -> Unit) {
        val row = SettingRow(this, label, arrows = false).compact()
        row.value.text = hint
        row.value.setTextColor(color)
        row.onStep = { onClick() }
        actionsBox.addView(row.view)
    }

    private fun open(intent: Intent) {
        runCatching { startActivity(intent) }.onFailure { Toast.makeText(this, it.message, Toast.LENGTH_LONG).show() }
    }

    private var resumed = false
    private var askedApproval = false
    private var shownState = false to false

    /** Refresca el texto cada segundo; las filas solo cuando cambia lo que falta (rehacerlas mueve el foco). */
    private val stateWatcher = object : Runnable {
        override fun run() {
            val svc = RemoteBridgeService.instance ?: return
            if (isFinishing || isDestroyed) return
            val full = allButtonsWork(svc)
            val a11y = RemoteAccessibilityService.instance != null
            if (shownState != (full to a11y)) {
                render()
                return
            }
            bridgeStatus.text = when {
                full -> getString(R.string.web_remote_bridge_ok)
                svc.adb.status == AdbBridge.Status.WAITING_APPROVAL -> getString(R.string.web_remote_adb_waiting)
                a11y -> getString(R.string.web_remote_a11y_on)
                svc.adb.status == AdbBridge.Status.NO_ADB -> getString(R.string.web_remote_adb_no_adb)
                svc.adb.status == AdbBridge.Status.ERROR -> getString(R.string.web_remote_adb_error, svc.adb.detail)
                svc.adb.status == AdbBridge.Status.NEEDS_APPROVAL -> getString(R.string.web_remote_bridge_unpaired)
                else -> getString(R.string.web_remote_adb_connecting)
            }
            bridgeStatus.setTextColor(if (full || a11y) 0xFF34D399.toInt() else 0xFFFBBF24.toInt())
            main.postDelayed(this, 1000L)
        }
    }

    private fun refreshQr(svc: RemoteBridgeService) {
        val pin = svc.currentPin()
        val port = svc.currentPort()
        pinView.text = "PIN $pin"
        io.execute {
            val ip = LanNetwork.findLocalIpv4()
            val url = if (ip != null) "http://$ip:$port/remote" else null
            val qrBmp = url?.let { runCatching { QrMatrix.toBitmap("$it?t=$pin", dpi(240f)) }.getOrNull() }
            main.post {
                if (isFinishing || isDestroyed) return@post
                urlView.text = url ?: getString(R.string.upload_no_wifi)
                if (qrBmp != null) qrView.setImageBitmap(qrBmp)
            }
        }
    }

    /** El valor a ancho fijo (250dp) partía las etiquetas largas en 3 líneas en esta tarjeta estrecha. */
    private fun SettingRow.compact() = apply {
        value.layoutParams = LinearLayout.LayoutParams(-2, -2).apply { marginStart = dpi(16f) }
    }

    private companion object {
        const val MUTED = 0xB3FFFFFF.toInt()
    }
}

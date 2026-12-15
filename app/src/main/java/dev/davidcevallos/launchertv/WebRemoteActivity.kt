package dev.davidcevallos.launchertv

import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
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
 * Pantalla de configuración del Control Web / PWA para iPhone (Safari) y cualquier navegador.
 * Desactivado por defecto (opt-in): muestra QR + PIN, permite emparejar el puente loopback para
 * control completo dentro de cualquier app y revocar todos los dispositivos vinculados.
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
    }

    // También al volver del ajuste de permiso del sistema.
    override fun onResume() {
        super.onResume()
        render()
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
        val enabled = prefs.webRemoteEnabled
        val svc = RemoteBridgeService.instance

        val toggleRow = SettingRow(this, getString(R.string.web_remote_toggle), arrows = true).compact()
        toggleRow.value.text = if (enabled) "Activado" else "Desactivado"
        toggleRow.value.setTextColor(if (enabled) Theme.accent(this) else 0x99FFFFFF.toInt())
        toggleRow.onStep = {
            val next = !prefs.webRemoteEnabled
            prefs.webRemoteEnabled = next
            if (next) RemoteBridgeService.startIfEnabled(this) else RemoteBridgeService.stop(this)
            main.postDelayed({ if (!isFinishing && !isDestroyed) render() }, 350L)
        }
        actionsBox.addView(toggleRow.view)

        if (enabled && svc != null) {
            val connected = svc.isBridgeConnected() || svc.adb.isReady
            bridgeStatus.text = if (connected) {
                getString(R.string.web_remote_bridge_ok)
            } else {
                getString(R.string.web_remote_bridge_unpaired)
            }
            bridgeStatus.setTextColor(if (connected) 0xFF34D399.toInt() else 0xFFFBBF24.toInt())

            if (!RemoteBridgeService.canOpenFromBackground(this)) {
                val allowRow = SettingRow(this, getString(R.string.web_remote_allow_open), arrows = false).compact()
                allowRow.value.text = "OK"
                allowRow.value.setTextColor(Theme.accent(this))
                allowRow.onStep = {
                    runCatching {
                        startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")),
                        )
                    }.onFailure { Toast.makeText(this, it.message, Toast.LENGTH_LONG).show() }
                }
                actionsBox.addView(allowRow.view)
            }

            addAdbRow(svc)

            val a11yOn = RemoteAccessibilityService.isEnabled(this)
            val a11yRow = SettingRow(
                this,
                getString(if (a11yOn) R.string.web_remote_a11y_on else R.string.web_remote_a11y),
                arrows = false,
            ).compact()
            a11yRow.value.text = if (a11yOn) "Ajustes" else "Activar"
            a11yRow.value.setTextColor(if (a11yOn) 0xB3FFFFFF.toInt() else Theme.accent(this))
            a11yRow.onStep = {
                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                    .onFailure { Toast.makeText(this, it.message, Toast.LENGTH_LONG).show() }
            }
            actionsBox.addView(a11yRow.view)

            val pinRow = SettingRow(this, getString(R.string.upload_new_pin), arrows = false).compact()
            pinRow.value.text = "OK"
            pinRow.value.setTextColor(0xB3FFFFFF.toInt())
            pinRow.onStep = {
                svc.regeneratePin()
                refreshQr(svc)
            }
            actionsBox.addView(pinRow.view)

            val revokeRow = SettingRow(
                this,
                getString(R.string.web_remote_revoke, tokenStore.deviceCount()),
                arrows = false,
            ).compact()
            revokeRow.value.text = "OK"
            revokeRow.value.setTextColor(0xFFF87171.toInt())
            revokeRow.onStep = {
                tokenStore.revokeAll()
                Toast.makeText(this, R.string.web_remote_revoked, Toast.LENGTH_SHORT).show()
                render()
            }
            actionsBox.addView(revokeRow.view)
            refreshQr(svc)
        } else {
            bridgeStatus.text = if (enabled) "Iniciando servidor local…" else getString(R.string.web_remote_off_hint)
            bridgeStatus.setTextColor(0x99FFFFFF.toInt())
            qrView.setImageDrawable(null)
            pinView.text = if (enabled) "…" else "APAGADO"
            urlView.text = ""
            if (enabled) main.postDelayed({ if (!isFinishing && !isDestroyed) render() }, 400L)
        }

        val closeRow = SettingRow(this, getString(R.string.default_launcher_back), arrows = false).compact()
        closeRow.value.text = "OK"
        closeRow.value.setTextColor(0xB3FFFFFF.toInt())
        closeRow.onStep = { finish() }
        actionsBox.addView(closeRow.view)

        toggleRow.view.requestFocus()
    }

    private fun addAdbRow(svc: RemoteBridgeService) {
        val on = prefs.adbControlEnabled
        val row = SettingRow(
            this,
            getString(if (on) R.string.web_remote_adb_disable else R.string.web_remote_adb),
            arrows = false,
        ).compact()
        row.value.text = if (on) "Apagar" else "Activar"
        row.value.setTextColor(if (on) 0xB3FFFFFF.toInt() else Theme.accent(this))
        row.onStep = {
            prefs.adbControlEnabled = !on
            if (!on) {
                svc.adb.start()
                Toast.makeText(this, R.string.web_remote_adb_waiting, Toast.LENGTH_LONG).show()
            } else {
                svc.adb.stop()
            }
            render()
        }
        actionsBox.addView(row.view)
        if (on) watchAdb(svc)
    }

    /** Refresca solo el texto de estado (re-renderizar movería el foco del control remoto). */
    private fun watchAdb(svc: RemoteBridgeService) {
        main.removeCallbacks(adbWatcher)
        adbSvc = svc
        main.post(adbWatcher)
    }

    private var adbSvc: RemoteBridgeService? = null
    private val adbWatcher = object : Runnable {
        override fun run() {
            val svc = adbSvc ?: return
            if (isFinishing || isDestroyed || !prefs.adbControlEnabled) return
            val a = svc.adb
            bridgeStatus.text = when (a.status) {
                AdbBridge.Status.READY -> getString(R.string.web_remote_adb_on)
                AdbBridge.Status.WAITING_APPROVAL -> getString(R.string.web_remote_adb_waiting)
                AdbBridge.Status.NO_ADB -> getString(R.string.web_remote_adb_no_adb)
                AdbBridge.Status.ERROR -> getString(R.string.web_remote_adb_error, a.detail)
                else -> getString(R.string.web_remote_adb_connecting)
            }
            bridgeStatus.setTextColor(if (a.isReady) 0xFF34D399.toInt() else 0xFFFBBF24.toInt())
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
}

package dev.davidcevallos.launchertv

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Pantalla del TV para subir fondos propios (imágenes y videos cortos):
 *  - Método principal: servidor HTTP local efímero + QR + PIN (funciona desde iPhone/Android sin instalar nada).
 *  - Anuncio mDNS temporal (_davidlauncher-wp._tcp.) para que la app TV Remote detecte el puerto al instante.
 *  - Fallback SAF (ACTION_OPEN_DOCUMENT) cuando el dispositivo dispone de selector de archivos.
 * El servidor se detiene automáticamente al salir de esta pantalla o tras 10 minutos sin actividad.
 */
class UploadWallpaperActivity : BaseActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var qrImage: ImageView
    private lateinit var pinLabel: TextView
    private lateinit var urlLabel: TextView
    private lateinit var statusLog: TextView
    private lateinit var actionsList: LinearLayout

    private var server: LocalWebServer? = null
    private var nsdManager: NsdManager? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var serverIp: String? = null

    private val idleWatchdog = object : Runnable {
        override fun run() {
            val srv = server ?: return
            if (System.currentTimeMillis() - srv.lastActivityAt >= IDLE_TIMEOUT_MS) {
                Toast.makeText(this@UploadWallpaperActivity, R.string.upload_timeout, Toast.LENGTH_LONG).show()
                finish()
                return
            }
            main.postDelayed(this, 15_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_upload_wallpaper)

        qrImage = findViewById(R.id.qrImage)
        pinLabel = findViewById(R.id.pinLabel)
        urlLabel = findViewById(R.id.urlLabel)
        statusLog = findViewById(R.id.statusLog)
        actionsList = findViewById(R.id.actionsList)

        stylePanel(findViewById(R.id.qrPanel))
        stylePanel(findViewById(R.id.infoPanel))
        showWallpaperBackdrop(findViewById(R.id.backdrop), io, main)

        buildActionButtons()
    }

    override fun onStart() {
        super.onStart()
        startServer()
    }

    override fun onPause() {
        if (isFinishing) stopServer()
        super.onPause()
    }

    override fun onStop() {
        stopServer()
        super.onStop()
    }

    override fun onDestroy() {
        stopServer()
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

    private fun buildActionButtons() {
        actionsList.removeAllViews()

        val renewRow = SettingRow(this, getString(R.string.upload_new_pin), arrows = false)
        renewRow.value.text = "OK"
        renewRow.value.setTextColor(0xB3FFFFFF.toInt())
        renewRow.onStep = {
            server?.let { srv ->
                val newPin = srv.regeneratePin()
                renderQrAndPin(serverIp, srv.port, newPin)
                statusLog.text = getString(R.string.upload_pin_renewed)
            }
        }
        actionsList.addView(renewRow.view)

        val safIntent = createSafIntent()
        val hasSaf = packageManager.resolveActivity(safIntent, 0) != null
        val safRow = SettingRow(this, getString(R.string.upload_saf_btn), arrows = false)
        safRow.value.text = if (hasSaf) "OK" else getString(R.string.upload_saf_unavailable)
        safRow.value.setTextColor(if (hasSaf) Theme.accent(this) else 0x80FFFFFF.toInt())
        safRow.onStep = { openSafPicker() }
        actionsList.addView(safRow.view)

        val closeRow = SettingRow(this, getString(R.string.upload_done_btn), arrows = false)
        closeRow.value.text = "OK"
        closeRow.value.setTextColor(Theme.accent(this))
        closeRow.onStep = {
            stopServer()
            finish()
        }
        actionsList.addView(closeRow.view)

        closeRow.view.requestFocus()
    }

    private fun startServer() {
        if (server != null) return
        io.execute {
            val ip = LanNetwork.findLocalIpv4()
            val srv = LocalWebServer(
                context = applicationContext,
                onEvent = { msg -> main.post { if (!isFinishing) statusLog.text = msg } },
            )
            val port = runCatching { srv.start() }.getOrElse {
                main.post {
                    statusLog.text = getString(R.string.upload_server_error, it.message ?: "")
                }
                return@execute
            }
            server = srv
            serverIp = ip
            registerNsd(port)
            main.post {
                if (isFinishing || isDestroyed) {
                    stopServer()
                    return@post
                }
                renderQrAndPin(ip, port, srv.pin)
                main.postDelayed(idleWatchdog, 15_000L)
            }
        }
    }

    private fun stopServer() {
        main.removeCallbacks(idleWatchdog)
        unregisterNsd()
        server?.stop()
        server = null
    }

    private fun renderQrAndPin(ip: String?, port: Int, pin: String) {
        pinLabel.text = "PIN $pin"
        if (ip == null) {
            urlLabel.text = getString(R.string.upload_no_wifi)
            qrImage.setImageDrawable(null)
            return
        }
        val baseUrl = "http://$ip:$port"
        urlLabel.text = baseUrl
        val qrUrl = "$baseUrl/?t=$pin"
        io.execute {
            val bmp = runCatching { QrMatrix.toBitmap(qrUrl, dpi(256f)) }.getOrNull() ?: return@execute
            main.post { if (!isFinishing && !isDestroyed) qrImage.setImageBitmap(bmp) }
        }
    }

    private fun registerNsd(port: Int) {
        runCatching {
            val mgr = getSystemService(Context.NSD_SERVICE) as? NsdManager ?: return
            val info = NsdServiceInfo().apply {
                serviceName = "DavidLauncherTV"
                serviceType = NSD_SERVICE_TYPE
                setPort(port)
            }
            val listener = object : NsdManager.RegistrationListener {
                override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
                override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            }
            mgr.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdManager = mgr
            nsdListener = listener
        }
    }

    private fun unregisterNsd() {
        val listener = nsdListener ?: return
        nsdListener = null
        runCatching { nsdManager?.unregisterService(listener) }
        nsdManager = null
    }

    private fun createSafIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "*/*"
        putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
    }

    private fun openSafPicker() {
        val intent = createSafIntent()
        if (packageManager.resolveActivity(intent, 0) == null) {
            Toast.makeText(this, R.string.upload_saf_missing_hint, Toast.LENGTH_LONG).show()
            return
        }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_SAF)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.upload_saf_missing_hint, Toast.LENGTH_LONG).show()
        } catch (_: SecurityException) {
            Toast.makeText(this, R.string.upload_saf_missing_hint, Toast.LENGTH_LONG).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SAF || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        statusLog.text = getString(R.string.upload_processing)
        io.execute {
            val name = queryDisplayName(uri)
            val result = try {
                contentResolver.openInputStream(uri)?.use { stream ->
                    WallpaperImporter(applicationContext).importStream(stream, name)
                } ?: WallpaperImporter.Result.Error(400, "No se pudo abrir el archivo seleccionado.")
            } catch (e: Exception) {
                WallpaperImporter.Result.Error(500, "Error leyendo archivo: ${e.message ?: "desconocido"}")
            }
            main.post {
                if (isFinishing || isDestroyed) return@post
                when (result) {
                    is WallpaperImporter.Result.Success -> {
                        WallpaperStore(this).select(result.item.id)
                        statusLog.text = "✓ Importado y aplicado: ${result.item.name}"
                        Toast.makeText(this, getString(R.string.wallpaper_applied, result.item.name), Toast.LENGTH_SHORT).show()
                    }
                    is WallpaperImporter.Result.Error -> {
                        statusLog.text = "✗ ${result.message}"
                        Toast.makeText(this, result.message, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    companion object {
        const val NSD_SERVICE_TYPE = "_davidlauncher-wp._tcp."
        private const val REQ_SAF = 201
        private const val IDLE_TIMEOUT_MS = 10 * 60_000L
    }
}

package dev.davidcevallos.launchertv

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Pantalla de configuración y ayuda paso a paso para establecer David Launcher TV como inicio predeterminado.
 * Abre Settings.ACTION_HOME_SETTINGS con fallbacks seguros y ofrece instrucciones específicas para TVs
 * que ocultan la opción (como TCL Android TV 11), incluyendo los comandos ADB con la IP real del TV.
 */
class DefaultLauncherGuideActivity : BaseActivity() {

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private lateinit var statusBanner: TextView
    private lateinit var actionsBox: LinearLayout
    private lateinit var guideSteps: TextView
    private lateinit var adbCommands: TextView
    private lateinit var guideQr: ImageView

    private var triedSettings = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_default_launcher_guide)

        statusBanner = findViewById(R.id.statusBanner)
        actionsBox = findViewById(R.id.actionsBox)
        guideSteps = findViewById(R.id.guideSteps)
        adbCommands = findViewById(R.id.adbCommands)
        guideQr = findViewById(R.id.guideQr)

        stylePanel(findViewById(R.id.leftPanel))
        stylePanel(findViewById(R.id.rightPanel))
        showWallpaperBackdrop(findViewById(R.id.backdrop), io, main)

        guideSteps.text = getString(R.string.default_launcher_steps)
        buildActions()
        loadNetworkAndQr()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    override fun onDestroy() {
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

    private fun buildActions() {
        actionsBox.removeAllViews()

        val homeRow = SettingRow(this, getString(R.string.default_launcher_open_home), arrows = false)
        homeRow.value.text = "OK"
        homeRow.value.setTextColor(Theme.accent(this))
        homeRow.onStep = {
            triedSettings = true
            when (DefaultLauncherHelper.openHomeSettings(this)) {
                DefaultLauncherHelper.OpenedScreen.HOME_SETTINGS -> Unit
                DefaultLauncherHelper.OpenedScreen.DEFAULT_APPS ->
                    Toast.makeText(this, R.string.default_launcher_opened_defaults, Toast.LENGTH_LONG).show()
                DefaultLauncherHelper.OpenedScreen.GENERAL_SETTINGS ->
                    Toast.makeText(this, R.string.default_launcher_opened_general, Toast.LENGTH_LONG).show()
                DefaultLauncherHelper.OpenedScreen.NONE ->
                    Toast.makeText(this, R.string.default_launcher_none, Toast.LENGTH_LONG).show()
            }
        }
        actionsBox.addView(homeRow.view)

        val settingsRow = SettingRow(this, getString(R.string.default_launcher_open_settings), arrows = false)
        settingsRow.value.text = "OK"
        settingsRow.value.setTextColor(0xB3FFFFFF.toInt())
        settingsRow.onStep = {
            if (!DefaultLauncherHelper.openGeneralSettings(this)) {
                Toast.makeText(this, R.string.default_launcher_none, Toast.LENGTH_LONG).show()
            }
        }
        actionsBox.addView(settingsRow.view)

        val backRow = SettingRow(this, getString(R.string.default_launcher_back), arrows = false)
        backRow.value.text = "OK"
        backRow.value.setTextColor(0xB3FFFFFF.toInt())
        backRow.onStep = { finish() }
        actionsBox.addView(backRow.view)

        homeRow.view.requestFocus()
    }

    private fun refreshStatus() {
        when (val st = DefaultLauncherHelper.status(this)) {
            DefaultLauncherHelper.DefaultStatus.IsDefault -> {
                statusBanner.text = getString(R.string.default_launcher_status_active)
                statusBanner.setTextColor(0xFF34D399.toInt())
            }
            DefaultLauncherHelper.DefaultStatus.NoDefaultYet -> {
                statusBanner.text = getString(R.string.default_launcher_status_none)
                statusBanner.setTextColor(0xFFFBBF24.toInt())
            }
            is DefaultLauncherHelper.DefaultStatus.OtherDefault -> {
                val base = getString(R.string.default_launcher_status_other, st.label)
                statusBanner.text = if (triedSettings) {
                    "$base\n${getString(R.string.default_launcher_tcl_hint)}"
                } else {
                    base
                }
                statusBanner.setTextColor(0xFFFBBF24.toInt())
            }
        }
    }

    private fun loadNetworkAndQr() {
        io.execute {
            val ip = LanNetwork.findLocalIpv4() ?: "IP_DEL_TV"
            val cmdText = buildString {
                append("1. Activa Depuración USB / red en Ajustes → Sistema → Información (7 veces en Compilación).\n\n")
                append("2. En tu PC ejecuta:\n")
                append("adb connect $ip:5555\n")
                append("adb shell cmd package set-home-activity dev.davidcevallos.launchertv/.MainActivity\n\n")
                append("Para restaurar el inicio original:\n")
                append("adb shell cmd package set-home-activity com.google.android.tvlauncher/.MainActivity")
            }
            val qrBmp = runCatching { QrMatrix.toBitmap(GUIDE_URL, dpi(160f)) }.getOrNull()
            main.post {
                if (isFinishing || isDestroyed) return@post
                adbCommands.text = cmdText
                if (qrBmp != null) guideQr.setImageBitmap(qrBmp)
            }
        }
    }

    private companion object {
        const val GUIDE_URL = "https://www.davidcevallos.me/david-launcher-tv/"
    }
}

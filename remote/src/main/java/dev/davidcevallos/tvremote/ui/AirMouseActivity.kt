package dev.davidcevallos.tvremote.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import dev.davidcevallos.tvremote.R
import kotlin.math.roundToInt

/**
 * Pantalla experimental (Beta) de Mouse / Air Mouse tipo LG Magic Remote por Bluetooth HID.
 * Permite mover el puntero nativo del TV moviendo el celular (giroscopio) o deslizando como trackpad.
 */
class AirMouseActivity : Activity() {

    private var controller: AirMouseController? = null
    private lateinit var statusView: TextView
    private lateinit var gyroBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            Toast.makeText(this, "Air Mouse (Beta) requiere Android 9 o superior", Toast.LENGTH_LONG).show()
            finish()
            return
        }
        setContentView(buildLayout())
        ensureBluetoothPermissionAndStart()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            controller?.stop()
        }
        controller = null
        super.onDestroy()
    }

    private fun buildLayout(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0B0D14.toInt())
            setPadding(dp(20), dp(18), dp(20), dp(20))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        header.addView(TextView(this).apply {
            text = "Air Mouse (Beta)"
            setTextColor(Color.WHITE)
            textSize = 22f
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        })
        header.addView(Button(this, null, 0, R.style.Chip).apply {
            text = "Elegir TV BT"
            setOnClickListener { pickBondedTv() }
        })
        root.addView(header)

        statusView = TextView(this).apply {
            text = "Iniciando perfil Mouse Bluetooth HID…"
            setTextColor(0xFFA3A3AD.toInt())
            textSize = 13f
            setPadding(0, dp(6), 0, dp(12))
        }
        root.addView(statusView)

        // Trackpad táctil (siempre disponible además del giroscopio)
        var lastX = 0f
        var lastY = 0f
        var downTime = 0L
        var movedDist = 0f
        val pad = TextView(this).apply {
            text = "Trackpad táctil\nDesliza para mover el puntero · Toca para clic"
            gravity = Gravity.CENTER
            setTextColor(0x88FFFFFF.toInt())
            textSize = 15f
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(0xFF1C1C22.toInt())
                setStroke(dp(1), 0x33FFFFFF)
            }
            layoutParams = LinearLayout.LayoutParams(-1, 0, 1f)
            setOnTouchListener { _, e ->
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@setOnTouchListener true
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        lastX = e.x; lastY = e.y; downTime = System.currentTimeMillis(); movedDist = 0f
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ((e.x - lastX) * 1.4f).roundToInt()
                        val dy = ((e.y - lastY) * 1.4f).roundToInt()
                        movedDist += kotlin.math.hypot((e.x - lastX).toDouble(), (e.y - lastY).toDouble()).toFloat()
                        controller?.move(dx, dy)
                        lastX = e.x; lastY = e.y
                    }
                    MotionEvent.ACTION_UP -> {
                        if (movedDist < dp(10) && System.currentTimeMillis() - downTime < 260) {
                            controller?.click(AirMouseController.BTN_LEFT)
                        }
                    }
                }
                true
            }
        }
        root.addView(pad)

        // Botones de clic y giroscopio tipo LG Magic Remote
        val clicks = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }
        }
        clicks.addView(Button(this, null, 0, R.style.Chip).apply {
            text = "Clic izquierdo"
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginEnd = dp(8) }
            setOnClickListener { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) controller?.click(AirMouseController.BTN_LEFT) }
        })
        clicks.addView(Button(this, null, 0, R.style.Chip).apply {
            text = "Clic derecho / Atrás"
            layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
            setOnClickListener { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) controller?.click(AirMouseController.BTN_RIGHT) }
        })
        root.addView(clicks)

        gyroBtn = Button(this, null, 0, R.style.Chip).apply {
            text = "Mantén presionado para mover en el aire (giroscopio)"
            layoutParams = LinearLayout.LayoutParams(-1, dp(54)).apply { topMargin = dp(10) }
            setOnTouchListener { v, e ->
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return@setOnTouchListener true
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.isPressed = true
                        controller?.setGyroEnabled(true)
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.isPressed = false
                        controller?.setGyroEnabled(false)
                    }
                }
                true
            }
        }
        root.addView(gyroBtn)

        val sensLabel = TextView(this).apply {
            text = "Sensibilidad del giroscopio"
            setTextColor(0xFFA3A3AD.toInt())
            textSize = 12f
            setPadding(0, dp(10), 0, dp(2))
        }
        root.addView(sensLabel)
        root.addView(SeekBar(this).apply {
            max = 35
            progress = 18
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        controller?.sensitivity = (p + 5).toFloat()
                    }
                }
                override fun onStartTrackingTouch(s: SeekBar?) = Unit
                override fun onStopTrackingTouch(s: SeekBar?) = Unit
            })
        })

        return root
    }

    private fun ensureBluetoothPermissionAndStart() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val need = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
                .filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
            if (need.isNotEmpty()) {
                requestPermissions(need.toTypedArray(), REQ_BT)
                return
            }
        }
        startController()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        if (requestCode == REQ_BT && results.all { it == PackageManager.PERMISSION_GRANTED }) {
            startController()
        } else {
            statusView.text = "Permiso Bluetooth denegado. Concédelo para usar Air Mouse (Beta)."
        }
    }

    private fun startController() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val c = AirMouseController(this) { _, msg ->
            runOnUiThread { statusView.text = msg }
        }
        controller = c
        if (!c.hasGyroscope) {
            gyroBtn.text = "Sin giroscopio en este celular (usa el trackpad arriba)"
            gyroBtn.isEnabled = false
        }
        c.start()
    }

    private fun pickBondedTv() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val devices = controller?.bondedDevices().orEmpty()
        if (devices.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Emparejar TV por Bluetooth")
                .setMessage("Primero vincula tu celular con el TV en los ajustes Bluetooth (o en el TV: Ajustes → Controles y accesorios → Añadir accesorio).")
                .setPositiveButton("Abrir Bluetooth") { _, _ ->
                    runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
            return
        }
        val names = devices.map { runCatching { it.name }.getOrNull() ?: it.address }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Conectar Air Mouse a…")
            .setItems(names) { _, which -> controller?.connectTo(devices[which]) }
            .setNeutralButton("Ajustes Bluetooth") { _, _ ->
                runCatching { startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
            }
            .show()
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private companion object {
        const val REQ_BT = 301
    }
}

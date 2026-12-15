package dev.davidcevallos.tvremote.ui

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Controlador experimental (Beta) de ratón Bluetooth HID + giroscopio estilo LG Magic Remote.
 * Requiere Android 9+ (API 28+) y emparejamiento Bluetooth con el TV. Sin root ni ADB.
 */
@TargetApi(Build.VERSION_CODES.P)
class AirMouseController(
    context: Context,
    private val onStateChanged: (connected: Boolean, status: String) -> Unit,
) : SensorEventListener {

    private val appContext = context.applicationContext
    private val btManager = appContext.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter? = btManager?.adapter
    private val sensors = appContext.getSystemService(SensorManager::class.java)
    private val gyro: Sensor? = sensors?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)
    private val executor = Executors.newSingleThreadExecutor()

    private var hidDevice: BluetoothHidDevice? = null
    private var hostDevice: BluetoothDevice? = null
    private var registered = false

    @Volatile var gyroActive = false
    @Volatile var sensitivity = 18f
    private var buttonsMask = 0

    val hasGyroscope: Boolean get() = gyro != null

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            this@AirMouseController.registered = registered
            if (registered && pluggedDevice != null) {
                hostDevice = pluggedDevice
                onStateChanged(true, "Mouse Bluetooth conectado a ${safeName(pluggedDevice)}")
            } else if (registered) {
                onStateChanged(false, "Listo: selecciona tu TV emparejado por Bluetooth o añádelo desde Ajustes del TV")
            } else {
                hostDevice = null
                onStateChanged(false, "Perfil HID Bluetooth detenido")
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice?, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    hostDevice = device
                    onStateChanged(true, "Conectado a ${safeName(device)}")
                }
                BluetoothProfile.STATE_CONNECTING -> {
                    onStateChanged(false, "Conectando mouse Bluetooth…")
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    if (hostDevice == device) hostDevice = null
                    onStateChanged(false, "Mouse Bluetooth desconectado")
                }
            }
        }
    }

    private val profileListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile != BluetoothProfile.HID_DEVICE) return
            val hid = proxy as BluetoothHidDevice
            hidDevice = hid
            val sdp = BluetoothHidDeviceAppSdpSettings(
                "David TV Air Mouse",
                "Mouse Bluetooth HID (Beta)",
                "David Launcher TV",
                BluetoothHidDevice.SUBCLASS1_MOUSE,
                MOUSE_DESCRIPTOR,
            )
            hid.registerApp(sdp, null, null, executor, hidCallback)
        }

        override fun onServiceDisconnected(profile: Int) {
            hidDevice = null
            hostDevice = null
            registered = false
            onStateChanged(false, "Servicio Bluetooth HID desconectado")
        }
    }

    @SuppressLint("MissingPermission")
    fun start(): Boolean {
        val bt = adapter
        if (bt == null || !bt.isEnabled) {
            onStateChanged(false, "Activa Bluetooth en el celular para usar Air Mouse (Beta)")
            return false
        }
        bt.getProfileProxy(appContext, profileListener, BluetoothProfile.HID_DEVICE)
        return true
    }

    @SuppressLint("MissingPermission")
    fun bondedDevices(): List<BluetoothDevice> =
        runCatching { adapter?.bondedDevices?.toList().orEmpty() }.getOrDefault(emptyList())

    @SuppressLint("MissingPermission")
    fun connectTo(device: BluetoothDevice) {
        val hid = hidDevice ?: return
        onStateChanged(false, "Conectando a ${safeName(device)}…")
        runCatching { hid.connect(device) }
            .onFailure { onStateChanged(false, "No se pudo conectar: ${it.message}") }
    }

    fun setGyroEnabled(enabled: Boolean) {
        gyroActive = enabled && gyro != null
        sensors?.unregisterListener(this)
        if (gyroActive && gyro != null) {
            sensors?.registerListener(this, gyro, SensorManager.SENSOR_DELAY_GAME)
        }
    }

    fun move(dx: Int, dy: Int, wheel: Int = 0) {
        val clampedX = dx.coerceIn(-127, 127)
        val clampedY = dy.coerceIn(-127, 127)
        val clampedW = wheel.coerceIn(-127, 127)
        if (clampedX == 0 && clampedY == 0 && clampedW == 0) return
        sendReport(buttonsMask, clampedX, clampedY, clampedW)
    }

    fun click(buttonBit: Int) {
        sendReport(buttonBit, 0, 0, 0)
        sendReport(0, 0, 0, 0)
    }

    fun setButton(buttonBit: Int, down: Boolean) {
        buttonsMask = if (down) (buttonsMask or buttonBit) else (buttonsMask and buttonBit.inv())
        sendReport(buttonsMask, 0, 0, 0)
    }

    override fun onSensorChanged(event: SensorEvent) {
        if (!gyroActive || hostDevice == null) return
        // En retrato: giro horizontal (yaw = values[2]) mueve X; inclinación vertical (pitch = values[0]) mueve Y.
        val yaw = event.values[2]
        val pitch = event.values[0]
        val dx = if (abs(yaw) > DEADZONE) (-yaw * sensitivity).roundToInt() else 0
        val dy = if (abs(pitch) > DEADZONE) (-pitch * sensitivity).roundToInt() else 0
        if (dx != 0 || dy != 0) move(dx, dy)
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    @SuppressLint("MissingPermission")
    fun stop() {
        setGyroEnabled(false)
        runCatching {
            hostDevice?.let { hidDevice?.disconnect(it) }
            if (registered) hidDevice?.unregisterApp()
            hidDevice?.let { adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
        }
        hostDevice = null
        hidDevice = null
        registered = false
        executor.shutdownNow()
    }

    @SuppressLint("MissingPermission")
    private fun sendReport(buttons: Int, dx: Int, dy: Int, wheel: Int) {
        val hid = hidDevice ?: return
        val host = hostDevice ?: return
        val report = byteArrayOf(buttons.toByte(), dx.toByte(), dy.toByte(), wheel.toByte())
        runCatching { hid.sendReport(host, REPORT_ID, report) }
    }

    @SuppressLint("MissingPermission")
    private fun safeName(d: BluetoothDevice?): String =
        runCatching { d?.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: d?.address ?: "TV"

    companion object {
        const val BTN_LEFT = 1
        const val BTN_RIGHT = 2
        private const val REPORT_ID = 1
        private const val DEADZONE = 0.045f

        /** Descriptor HID estándar de ratón (3 botones + ejes relativos X/Y + rueda). */
        private val MOUSE_DESCRIPTOR = byteArrayOf(
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x02, // Usage (Mouse)
            0xA1.toByte(), 0x01, // Collection (Application)
            0x85.toByte(), REPORT_ID.toByte(), // Report ID (1)
            0x09, 0x01, // Usage (Pointer)
            0xA1.toByte(), 0x00, // Collection (Physical)
            0x05, 0x09, // Usage Page (Buttons)
            0x19, 0x01, // Usage Minimum (1)
            0x29, 0x03, // Usage Maximum (3)
            0x15, 0x00, // Logical Minimum (0)
            0x25, 0x01, // Logical Maximum (1)
            0x95.toByte(), 0x03, // Report Count (3)
            0x75, 0x01, // Report Size (1)
            0x81.toByte(), 0x02, // Input (Data, Variable, Absolute)
            0x95.toByte(), 0x01, // Report Count (1)
            0x75, 0x05, // Report Size (5 padding bits)
            0x81.toByte(), 0x03, // Input (Constant)
            0x05, 0x01, // Usage Page (Generic Desktop)
            0x09, 0x30, // Usage (X)
            0x09, 0x31, // Usage (Y)
            0x09, 0x38, // Usage (Wheel)
            0x15, 0x81.toByte(), // Logical Minimum (-127)
            0x25, 0x7F, // Logical Maximum (127)
            0x75, 0x08, // Report Size (8)
            0x95.toByte(), 0x03, // Report Count (3)
            0x81.toByte(), 0x06, // Input (Data, Variable, Relative)
            0xC0.toByte(), // End Collection
            0xC0.toByte(), // End Collection
        )
    }
}

package dev.davidcevallos.tvremote.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognizerIntent
import android.text.InputFilter
import android.text.InputType
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import dev.davidcevallos.tvremote.R
import dev.davidcevallos.tvremote.core.Keys
import dev.davidcevallos.tvremote.core.PairingSession
import dev.davidcevallos.tvremote.core.Remote
import dev.davidcevallos.tvremote.core.RemoteSession
import java.util.Locale
import java.util.concurrent.Executors
import javax.net.ssl.SSLException

class MainActivity : Activity() {

    // ---------- Estado ----------
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private val prefs by lazy { getSharedPreferences("tv", MODE_PRIVATE) }
    private val identity by lazy { IdentityStore.loadOrCreate(this) }
    private val shortcutStore by lazy { ShortcutStore(this) }
    private var lastError: Throwable? = null
    private var lastLaunchedShortcut: RemoteShortcut? = null
    private lateinit var discovery: TvDiscovery

    @Volatile private var session: RemoteSession? = null
    private var ready = false
    private var started = false
    private var retries = 0
    private var volumeText = ""
    private var voice: VoiceStreamer? = null
    private var micHeld = false
    private var dictationTarget = DICTATE_TO_TV

    private val host get() = prefs.getString(K_HOST, null)

    // ---------- Vistas ----------
    private lateinit var setup: View
    private lateinit var remote: View
    private lateinit var typePanel: View
    private lateinit var typeField: EditText
    private lateinit var statusDot: View
    private lateinit var statusText: TextView
    private lateinit var tvName: TextView
    private lateinit var imeHint: TextView
    private lateinit var found: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        setup = findViewById(R.id.setup)
        remote = findViewById(R.id.remote)
        typePanel = findViewById(R.id.typePanel)
        typeField = findViewById(R.id.typeField)
        statusDot = findViewById(R.id.statusDot)
        statusText = findViewById(R.id.statusText)
        tvName = findViewById(R.id.tvName)
        imeHint = findViewById(R.id.imeHint)
        found = findViewById(R.id.found)

        discovery = TvDiscovery(this) { name, ip -> addFoundTv(name, ip) }
        bindSetup()
        bindRemote()
        bindKeyboard()
        bindWriteMode()
    }

    override fun onStart() {
        super.onStart()
        started = true
        if (host == null) showSetup() else { showRemote(); connect() }
    }

    override fun onStop() {
        super.onStop()
        started = false
        discovery.stop()
        stopVoice()
        disconnect()
    }

    override fun onDestroy() {
        if (dictationReady) dictation.destroy()
        io.shutdownNow()
        super.onDestroy()
    }

    // ======================================================================
    // Setup y emparejamiento
    // ======================================================================

    private fun bindSetup() {
        val ip = findViewById<EditText>(R.id.ip)
        val go = { ip.text.toString().trim().takeIf { it.isNotEmpty() }?.let { selectTv(it, it) } }
        findViewById<Button>(R.id.connectIp).setOnClickListener { go() }
        ip.setOnEditorActionListener { _, _, _ -> go(); true }
        findViewById<Button>(R.id.installOnTv).setOnClickListener { pickTvToInstall(ip.text.toString().trim()) }
    }

    private fun pickTvToInstall(typedIp: String) {
        val tvs = (0 until found.childCount).map { found.getChildAt(it) as Button }
        if (typedIp.isNotEmpty() || tvs.isEmpty()) return askInstall(typedIp)
        val names = tvs.map { it.text } + getString(R.string.install_other)
        AlertDialog.Builder(this)
            .setTitle(R.string.install_pick)
            .setItems(names.toTypedArray()) { _, i -> askInstall(tvs.getOrNull(i)?.tag as? String ?: "") }
            .show()
    }

    private fun askInstall(ip: String) {
        val input = EditText(this).apply {
            hint = getString(R.string.manual_ip)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setText(ip)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.install_tv)
            .setMessage(R.string.install_steps)
            .setView(input)
            .setPositiveButton(R.string.install_go, null)
            .setNegativeButton(R.string.cancel, null)
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            val go = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            val close = dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
            go.setOnClickListener {
                val host = input.text.toString().trim()
                go.isEnabled = false
                close.isEnabled = false
                input.visibility = View.GONE
                hideKeyboard()
                io.execute {
                    val result = runCatching {
                        TvInstaller.install(applicationContext, host, identity) { step -> main.post { dialog.setMessage(step) } }
                    }
                    main.post {
                        close.isEnabled = true
                        close.setText(android.R.string.ok)
                        result.onSuccess { dialog.setMessage(getString(R.string.install_done)) }.onFailure {
                            dialog.setMessage((it.message ?: it.javaClass.simpleName) + getString(R.string.install_failed))
                            input.visibility = View.VISIBLE
                            go.isEnabled = true
                        }
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showSetup() {
        setup.visibility = View.VISIBLE
        remote.visibility = View.GONE
        typePanel.visibility = View.GONE
        found.removeAllViews()
        discovery.start()
    }

    private fun addFoundTv(name: String, ip: String) {
        for (i in 0 until found.childCount) if (found.getChildAt(i).tag == ip) return
        found.addView(Button(this, null, 0, R.style.Chip).apply {
            tag = ip
            text = "$name  ·  $ip"
            layoutParams = LinearLayout.LayoutParams(-1, dp(56)).apply { bottomMargin = dp(10) }
            setOnClickListener { selectTv(name, ip) }
        })
    }

    private fun selectTv(name: String, ip: String) {
        discovery.stop()
        prefs.edit().putString(K_HOST, ip).putString(K_NAME, name).remove(K_PIN).apply()
        hideKeyboard()
        showRemote()
        connect()
    }

    private fun startPairing() {
        val ip = host ?: return
        setStatus(Status.CONNECTING, getString(R.string.connecting))
        io.execute {
            val pairing = runCatching {
                PairingSession.start(ip, identity, "${Build.MANUFACTURER} ${Build.MODEL}".trim())
            }
            main.post {
                pairing.onSuccess { askPin(it) }
                    .onFailure { fail("No se pudo emparejar", it) }
            }
        }
    }

    private fun askPin(pairing: PairingSession) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(InputFilter.LengthFilter(6), InputFilter.AllCaps())
            textSize = 28f
            letterSpacing = 0.3f
            textAlignment = View.TEXT_ALIGNMENT_CENTER
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.pair_title)
            .setMessage(R.string.pair_msg)
            .setView(input)
            .setPositiveButton(R.string.pair_ok, null)
            .setNegativeButton(R.string.cancel) { _, _ -> io.execute { pairing.close() } }
            .setCancelable(false)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val pin = input.text.toString()
                if (pin.length != 6) return@setOnClickListener
                io.execute {
                    val ok = runCatching { pairing.finish(pin) }
                    main.post {
                        when {
                            ok.getOrNull() == true -> {
                                prefs.edit().putString(K_PIN, pairing.serverCertSha256).apply()
                                io.execute { pairing.close() }
                                dialog.dismiss()
                                connect()
                            }
                            ok.isSuccess -> { input.error = getString(R.string.pair_bad); input.selectAll() }
                            else -> {
                                dialog.dismiss()
                                fail("El TV rechazó el emparejamiento", ok.exceptionOrNull())
                            }
                        }
                    }
                }
            }
            input.requestFocus()
            dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.show()
    }

    // ======================================================================
    // Conexión
    // ======================================================================

    private fun connect() {
        val ip = host ?: return showSetup()
        if (session != null) return
        ready = false
        tvName.text = prefs.getString(K_NAME, ip)
        setStatus(Status.CONNECTING, getString(R.string.connecting))
        io.execute {
            try {
                session = RemoteSession.connect(ip, identity, prefs.getString(K_PIN, null), listener, model = Build.MODEL)
            } catch (e: SSLException) {
                main.post { if (started) startPairing() } // TV no reconoce este celular o cambió su cert
            } catch (e: Exception) {
                main.post { lastError = e; scheduleRetry() }
            }
        }
    }

    private fun disconnect() {
        val s = session ?: return
        session = null
        io.execute { s.close() }
    }

    private fun scheduleRetry() {
        if (!started) return
        if (retries++ < 3) {
            setStatus(Status.CONNECTING, getString(R.string.connecting))
            main.postDelayed({ if (started && session == null) connect() }, 1_500L * retries)
        } else {
            if (lastError != null) fail("Sin conexión con el TV", lastError)
            else setStatus(Status.OFFLINE, getString(R.string.offline))
        }
    }

    private val listener = object : RemoteSession.Listener {
        override fun onReady(tvModel: String, features: Int) = main.post {
            ready = true
            retries = 0
            lastError = null
            if (prefs.getString(K_NAME, null) == host && tvModel.isNotEmpty()) {
                prefs.edit().putString(K_NAME, tvModel).apply()
                tvName.text = tvModel
            }
            setStatus(Status.OK, getString(R.string.connected))
        }.let { }

        override fun onVolume(level: Int, max: Int, muted: Boolean) = main.post {
            volumeText = if (muted) "silenciado" else "vol $level"
            if (ready) setStatus(Status.OK, getString(R.string.connected))
        }.let { }

        override fun onLog(line: String) = main.post { log(line) }.let { }

        override fun onAppLinkResult(ok: Boolean, message: String) = main.post {
            if (ok) {
                statusText.text = message
                main.removeCallbacks(restoreStatus)
                main.postDelayed(restoreStatus, 2_500)
            } else {
                val shortcut = lastLaunchedShortcut
                statusText.text = message
                Toast.makeText(
                    this@MainActivity,
                    "$message · Si el TV bloquea accesos directos, ábrela desde el inicio del TV",
                    Toast.LENGTH_LONG,
                ).show()
                main.removeCallbacks(restoreStatus)
                main.postDelayed(restoreStatus, 4_000)
                if (shortcut != null) {
                    log("⚠ Falló abrir ${shortcut.label} (${shortcut.packages.joinToString()})")
                }
            }
        }.let { }

        override fun onFieldText(text: String) = main.post { syncFieldFromTv(text) }.let { }

        override fun onTextQueued() = main.post {
            if (!textQueued) Toast.makeText(this@MainActivity, "Abre el buscador en el TV (OK sobre el campo): el texto se enviará solo", Toast.LENGTH_LONG).show()
            textQueued = true
            refreshModeLabel()
        }.let { }

        override fun onImeField(active: Boolean) = main.post {
            if (active) textQueued = false
            // El TV dejó el campo: el siguiente buscador empieza limpio en el celular también
            if (!active && mirroring()) { syncingFromTv = true; typeField.text.clear(); syncingFromTv = false }
            imeActiveOnTv = active
            refreshModeLabel()
            if (active && typePanel.visibility != View.VISIBLE) openKeyboard()
        }.let { }

        override fun onDisconnected(error: Throwable?) = main.post {
            val wasReady = ready
            session = null
            ready = false
            when {
                !started -> Unit
                !wasReady && error is SSLException -> startPairing() // rechazado en el 1er mensaje (TLS 1.3)
                else -> scheduleRetry()
            }
        }.let { }
    }

    // ======================================================================
    // Control
    // ======================================================================

    private fun showRemote() {
        setup.visibility = View.GONE
        remote.visibility = View.VISIBLE
    }

    private fun send(code: Int, direction: Int = Remote.SHORT) {
        val s = session
        if (s == null) { connect(); return }
        s.key(code, direction)
    }

    private fun bindRemote() {
        findViewById<TouchpadView>(R.id.pad).onKey = { code, dir -> send(code, dir) }

        fun key(id: Int, code: Int) = findViewById<ImageButton>(id).setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            send(code)
        }
        key(R.id.back, Keys.BACK)
        key(R.id.home, Keys.HOME)
        key(R.id.playPause, Keys.MEDIA_PLAY_PAUSE)
        key(R.id.mute, Keys.VOLUME_MUTE)
        key(R.id.power, Keys.POWER)
        repeatable(R.id.volUp, Keys.VOLUME_UP)
        repeatable(R.id.volDown, Keys.VOLUME_DOWN)

        findViewById<ImageButton>(R.id.keyboard).setOnClickListener { openKeyboard() }
        bindMic(findViewById(R.id.mic))

        findViewById<View>(R.id.statusBox).setOnLongClickListener { showDiagnostics(); true }
        findViewById<View>(R.id.statusBox).setOnClickListener {
            when {
                session != null -> confirmChangeTv()
                lastError != null -> showErrorDetail()
                else -> { retries = 0; connect() }
            }
        }

        renderShortcuts()
    }

    private fun renderShortcuts() {
        val apps = findViewById<LinearLayout>(R.id.apps)
        apps.removeAllViews()
        addAssistantChip(apps)
        val shortcuts = shortcutStore.load()
        shortcuts.forEachIndexed { index, shortcut ->
            apps.addView(Button(this, null, 0, R.style.Chip).apply {
                text = shortcut.label
                layoutParams = LinearLayout.LayoutParams(-2, dp(44)).apply { marginEnd = dp(8) }
                setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    triggerShortcut(shortcut)
                }
                setOnLongClickListener {
                    showShortcutOptions(index, shortcuts)
                    true
                }
            })
        }
        apps.addView(Button(this, null, 0, R.style.Chip).apply {
            text = "Enviar fondo"
            layoutParams = LinearLayout.LayoutParams(-2, dp(44)).apply { marginEnd = dp(8) }
            setOnClickListener { startSendWallpaperFlow() }
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            apps.addView(Button(this, null, 0, R.style.Chip).apply {
                text = "Mouse (Beta)"
                layoutParams = LinearLayout.LayoutParams(-2, dp(44)).apply { marginEnd = dp(8) }
                setOnClickListener { startActivity(Intent(this@MainActivity, AirMouseActivity::class.java)) }
            })
        }
        apps.addView(Button(this, null, 0, R.style.Chip).apply {
            text = "＋ Editar"
            layoutParams = LinearLayout.LayoutParams(-2, dp(44)).apply { marginEnd = dp(8) }
            setOnClickListener { openShortcutEditor() }
        })
    }

    private fun triggerShortcut(shortcut: RemoteShortcut) {
        if (shortcut.keyCode != null) {
            send(shortcut.keyCode)
            return
        }
        val s = session
        if (s == null) {
            connect()
            Toast.makeText(this, "Conectando al TV… intenta de nuevo al conectar", Toast.LENGTH_SHORT).show()
            return
        }
        lastLaunchedShortcut = shortcut
        val candidates = (shortcut.links + shortcut.packages).distinct().toTypedArray()
        if (candidates.isEmpty()) {
            Toast.makeText(this, "Este acceso no tiene enlace ni paquete configurado", Toast.LENGTH_SHORT).show()
            return
        }
        statusText.text = "Abriendo ${shortcut.label}…"
        main.removeCallbacks(restoreStatus)
        main.postDelayed(restoreStatus, 3_000)
        s.launch(*candidates, label = shortcut.label)
    }

    private fun showShortcutOptions(index: Int, list: MutableList<RemoteShortcut>) {
        val item = list.getOrNull(index) ?: return
        val actions = ArrayList<Pair<String, () -> Unit>>()
        if (index > 0) {
            actions += "Mover a la izquierda" to {
                list.add(index - 1, list.removeAt(index))
                shortcutStore.save(list)
                renderShortcuts()
            }
        }
        if (index < list.lastIndex) {
            actions += "Mover a la derecha" to {
                list.add(index + 1, list.removeAt(index))
                shortcutStore.save(list)
                renderShortcuts()
            }
        }
        actions += "Quitar acceso" to {
            list.removeAt(index)
            shortcutStore.save(list)
            renderShortcuts()
        }
        actions += "Editar todos…" to { openShortcutEditor() }
        actions += getString(R.string.cancel) to { }
        AlertDialog.Builder(this)
            .setTitle(item.label)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun openShortcutEditor() {
        val current = shortcutStore.load()
        val currentIds = current.map { it.id }.toHashSet()
        val catalog = ShortcutStore.CATALOG
        val labels = catalog.map { it.label }.toTypedArray()
        val checked = BooleanArray(catalog.size) { catalog[it].id in currentIds }

        AlertDialog.Builder(this)
            .setTitle("Accesos directos")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Guardar") { _, _ ->
                val custom = current.filter { s -> catalog.none { it.id == s.id } }
                val selectedCatalog = catalog.filterIndexed { i, _ -> checked[i] }
                val ordered = current.filter { s -> selectedCatalog.any { it.id == s.id } } +
                    selectedCatalog.filter { s -> current.none { it.id == s.id } } +
                    custom
                shortcutStore.save(ordered)
                renderShortcuts()
            }
            .setNeutralButton("Añadir paquete…") { _, _ -> promptCustomShortcut() }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun promptCustomShortcut() {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(4))
        }
        val nameInput = EditText(this).apply { hint = "Nombre (ej. Pluto TV)"; setSingleLine() }
        val pkgInput = EditText(this).apply {
            hint = "Paquete o URL (ej. tv.pluto.android o https://…)"
            setSingleLine()
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        }
        box.addView(nameInput)
        box.addView(pkgInput)
        AlertDialog.Builder(this)
            .setTitle("Nuevo acceso directo")
            .setView(box)
            .setPositiveButton("Agregar") { _, _ ->
                val label = nameInput.text.toString().trim()
                val target = pkgInput.text.toString().trim()
                if (label.isEmpty() || target.isEmpty()) {
                    Toast.makeText(this, "Completa nombre y paquete/URL", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val list = shortcutStore.load()
                val isUrl = "://" in target
                list += RemoteShortcut(
                    id = "custom_${System.currentTimeMillis()}",
                    label = label,
                    links = if (isUrl) listOf(target) else listOf("market://launch?id=$target"),
                    packages = if (isUrl) emptyList() else listOf(target),
                )
                shortcutStore.save(list)
                renderShortcuts()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private var pendingUploadPin: String = ""
    private var pendingUploadPort: Int = WallpaperUploader.DEFAULT_PORT

    private fun startSendWallpaperFlow() {
        val ip = host
        if (ip.isNullOrBlank()) {
            Toast.makeText(this, "Primero conéctate a tu TV", Toast.LENGTH_SHORT).show()
            return
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val pinField = EditText(this).apply {
            hint = "PIN de 6 dígitos (Fondos → Subir fondo en el TV)"
            inputType = InputType.TYPE_CLASS_NUMBER
            filters = arrayOf(InputFilter.LengthFilter(6))
            textAlignment = View.TEXT_ALIGNMENT_CENTER
            textSize = 22f
            letterSpacing = 0.2f
        }
        val portField = EditText(this).apply {
            hint = "Puerto (por defecto ${WallpaperUploader.DEFAULT_PORT})"
            setText(pendingUploadPort.toString())
            inputType = InputType.TYPE_CLASS_NUMBER
        }
        box.addView(pinField)
        box.addView(portField)
        AlertDialog.Builder(this)
            .setTitle("Enviar fondo al TV")
            .setMessage("En el TV abre Fondos → Subir fondo y escribe el PIN que aparece en pantalla.")
            .setView(box)
            .setPositiveButton("Elegir foto/video") { _, _ ->
                val pin = pinField.text.toString().trim()
                val port = portField.text.toString().trim().toIntOrNull() ?: WallpaperUploader.DEFAULT_PORT
                if (pin.length != 6) {
                    Toast.makeText(this, "Escribe el PIN de 6 dígitos mostrado en el TV", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                pendingUploadPin = pin
                pendingUploadPort = port
                val pick = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "*/*"
                    putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                }
                try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(pick, REQ_PICK_WALLPAPER)
                } catch (_: ActivityNotFoundException) {
                    Toast.makeText(this, "No se encontró selector de archivos en este celular", Toast.LENGTH_SHORT).show()
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun uploadSelectedWallpaper(uri: android.net.Uri) {
        val ip = host ?: return
        val pin = pendingUploadPin
        val port = pendingUploadPort
        statusText.text = "Subiendo fondo al TV…"
        io.execute {
            val res = WallpaperUploader.upload(this, ip, port, pin, uri, applyNow = true) { pct ->
                main.post { statusText.text = "Subiendo fondo… $pct%" }
            }
            main.post {
                when (res) {
                    is WallpaperUploader.UploadResult.Ok -> {
                        Toast.makeText(this, "✓ Fondo enviado y aplicado: ${res.name}", Toast.LENGTH_LONG).show()
                        if (ready) setStatus(Status.OK, getString(R.string.connected))
                    }
                    is WallpaperUploader.UploadResult.Error -> {
                        Toast.makeText(this, res.message, Toast.LENGTH_LONG).show()
                        if (ready) setStatus(Status.OK, getString(R.string.connected))
                    }
                }
            }
        }
    }

    private fun addAssistantChip(apps: LinearLayout) {
        val chip = Button(this, null, 0, R.style.Chip).apply {
            text = "Asistente TV"
            layoutParams = LinearLayout.LayoutParams(-2, dp(44)).apply { marginEnd = dp(8) }
        }
        hold(chip, onDown = { startTvAssistant() }, onUp = { stopVoice() })
        apps.addView(chip, 0)
    }

    /** Mantener presionado repite (útil para el volumen). */
    private fun repeatable(id: Int, code: Int) {
        val view = findViewById<ImageButton>(id)
        val repeat = object : Runnable {
            override fun run() { send(code); view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); main.postDelayed(this, 120) }
        }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { v.isPressed = true; send(code); v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); main.postDelayed(repeat, 400) }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { v.isPressed = false; main.removeCallbacks(repeat) }
            }
            true
        }
    }

    private fun confirmChangeTv() {
        AlertDialog.Builder(this)
            .setTitle(R.string.change_tv)
            .setMessage("¿Desconectar de ${tvName.text} y buscar otro TV?")
            .setPositiveButton(R.string.change_tv) { _, _ ->
                disconnect()
                prefs.edit().clear().apply()
                showSetup()
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    /** Teclas de volumen físicas del celular controlan el TV mientras la app está abierta. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> Keys.VOLUME_UP
            KeyEvent.KEYCODE_VOLUME_DOWN -> Keys.VOLUME_DOWN
            else -> return super.dispatchKeyEvent(event)
        }
        if (session == null || remote.visibility != View.VISIBLE) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) send(code)
        return true
    }

    // ======================================================================
    // Voz → texto (dictado en el celular)
    // ======================================================================

    private var dictationReady = false
    private val dictation by lazy {
        dictationReady = true
        Dictation(this, language = { dictationLanguage }, onPartial = ::showLive, onFinal = ::onDictated, onError = ::onDictationError)
    }
    private var dictating = false
    private var pendingTarget = -1

    /** Mic azul: mantener, hablar, soltar → el texto se escribe en el TV. */
    private fun bindMic(button: ImageButton) = hold(button,
        onDown = { startDictation(DICTATE_TO_TV) },
        onUp = { stopDictation() },
    )

    private fun hold(v: View, onDown: () -> Unit, onUp: () -> Unit) {
        v.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    view.isPressed = true
                    view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    onDown()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { view.isPressed = false; onUp() }
            }
            true
        }
    }

    private fun hasMic() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun startDictation(target: Int) {
        if (!hasMic()) {
            pendingTarget = target
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        if (!dictation.available) { dictateWithDialog(target); return }
        dictationTarget = target
        dictating = true
        dictationBase = when {
            toPhoneField() -> typeField.text.toString()
            else -> session?.fieldText.orEmpty()
        }
        statusText.text = getString(R.string.listening) + " (" + Dictation.LANGUAGES[dictationLanguage] + ")"
        dictation.start()
    }

    private fun stopDictation() {
        if (dictating) dictation.stop()
    }

    /** Texto que ya había antes de dictar: lo dictado se agrega con un espacio. */
    private var dictationBase = ""

    private fun toPhoneField() = dictationTarget == DICTATE_TO_FIELD || typePanel.visibility == View.VISIBLE

    /** Mientras habla: el texto va apareciendo en vivo en el celular y en el TV (si el TV usa IME). */
    private fun showLive(text: String) {
        val joined = RemoteSession.join(dictationBase, text)
        when {
            toPhoneField() -> setFieldLocal(joined) // el espejo lo lleva al TV
            mirroring() -> session?.setText(joined)
            else -> statusText.text = "“$text”"
        }
    }

    private fun onDictated(text: String) {
        dictating = false
        val joined = RemoteSession.join(dictationBase, text)
        when {
            toPhoneField() -> setFieldLocal(joined)
            mirroring() -> {
                session?.setText(joined)
                statusText.text = "Escrito en el TV: “${if (text.length > 40) text.take(40) + "…" else text}”"
                main.removeCallbacks(restoreStatus); main.postDelayed(restoreStatus, 4_000)
            }
            else -> typeOnTv(text) // sin IME: tecla por tecla al final
        }
    }

    private fun setFieldLocal(text: String) {
        if (typeField.text.toString() == text) return
        typeField.setText(text)
        typeField.setSelection(text.length)
    }

    private fun onDictationError(message: String) {
        dictating = false
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        if (ready) setStatus(Status.OK, getString(R.string.connected))
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        if (requestCode != REQ_MIC || pendingTarget < 0) return
        val target = pendingTarget
        pendingTarget = -1
        if (results.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            Toast.makeText(this, "Listo: mantén el mic y habla", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, R.string.mic_denied, Toast.LENGTH_SHORT).show()
            dictateWithDialog(target) // el diálogo de Google no necesita el permiso de esta app
        }
    }

    /** Respaldo: diálogo de dictado del sistema (sin permiso de micrófono para esta app). */
    private fun dictateWithDialog(target: Int) {
        dictationTarget = target
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Habla para escribir en el TV")
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_DICTATE)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.no_stt, Toast.LENGTH_SHORT).show()
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != RESULT_OK) return
        when (requestCode) {
            REQ_DICTATE -> data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let(::onDictated)
            REQ_PICK_WALLPAPER -> data?.data?.let(::uploadSelectedWallpaper)
        }
    }

    // ======================================================================
    // Voz → Asistente del TV (audio crudo al TV, como el mic del control físico)
    // ======================================================================

    private fun startTvAssistant() {
        val s = session ?: return connect()
        if (!s.voiceSupported) {
            Toast.makeText(this, "Tu TV no acepta voz desde el celular; usa el mic azul", Toast.LENGTH_LONG).show()
            return
        }
        if (!hasMic()) { requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC); return }
        micHeld = true
        statusText.text = "Asistente del TV escuchando…"
        s.startVoice { id ->
            main.post {
                when {
                    id == null -> {
                        Toast.makeText(this, "El TV no abrió el asistente", Toast.LENGTH_SHORT).show()
                        if (ready) setStatus(Status.OK, getString(R.string.connected))
                    }
                    !micHeld -> s.endVoice(id) // soltó antes de que el TV abriera la sesión
                    else -> voice = VoiceStreamer(s, id).also { it.start() }
                }
            }
        }
    }

    private fun stopVoice() {
        micHeld = false
        voice?.stop()
        voice = null
        if (dictating) { dictation.stop(); dictating = false }
        if (ready) setStatus(Status.OK, getString(R.string.connected))
    }

    // ======================================================================
    // Teclado
    // ======================================================================

    /** Evita que un texto que llega del TV dispare otro envío (eco). */
    private var syncingFromTv = false
    private var lastLocalEdit = 0L
    private val pushMirror = Runnable { session?.setText(typeField.text.toString()) }

    private fun bindKeyboard() {
        findViewById<ImageButton>(R.id.sendText).setOnClickListener { submitTyped() }
        findViewById<ImageButton>(R.id.dictate).setOnClickListener {
            if (dictating) stopDictation() else startDictation(DICTATE_TO_FIELD)
        }
        findViewById<ImageButton>(R.id.dictate).setOnLongClickListener { toggleDictationLanguage(); true }
        // ⌫ y ↵: en modo espejo el borrado se hace en el campo del celular y se refleja en el TV
        findViewById<ImageButton>(R.id.delKey).setOnClickListener {
            if (mirroring()) {
                val t = typeField.text
                if (t.isNotEmpty()) t.delete(t.length - 1, t.length)
            } else send(Keys.DEL)
        }
        findViewById<ImageButton>(R.id.delKey).setOnLongClickListener {
            if (mirroring()) typeField.text.clear()
            true
        }
        findViewById<ImageButton>(R.id.enterKey).setOnClickListener { send(Keys.ENTER) }
        findViewById<ImageButton>(R.id.closeType).setOnClickListener { closeKeyboard() }
        typeField.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_SEARCH) { submitTyped(); true } else false
        }
        typeField.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
            override fun afterTextChanged(e: android.text.Editable?) {
                if (syncingFromTv || !mirroring()) return
                lastLocalEdit = android.os.SystemClock.uptimeMillis()
                main.removeCallbacks(pushMirror)
                main.postDelayed(pushMirror, 30) // la sesión ya agrupa: una edición en vuelo, sale el último texto
            }
        })
    }

    /** Espejo en vivo: el campo del celular y el del TV son el mismo texto (requiere IME en el TV). */
    private fun mirroring() = session?.usesIme(writeMode) == true

    /** El TV cambió su campo (otro buscador, o se escribió con el control): copiarlo al celular. */
    private fun syncFieldFromTv(text: String) {
        if (typePanel.visibility != View.VISIBLE || !mirroring()) return
        if (android.os.SystemClock.uptimeMillis() - lastLocalEdit < 1_500) return // el usuario está escribiendo
        if (typeField.text.toString() == text) return
        syncingFromTv = true
        typeField.setText(text)
        typeField.setSelection(text.length)
        syncingFromTv = false
    }

    private fun openKeyboard() {
        typePanel.visibility = View.VISIBLE
        session?.fieldText?.let { if (mirroring() && typeField.text.isEmpty()) syncFieldFromTv(it) }
        typeField.requestFocus()
        getSystemService(InputMethodManager::class.java).showSoftInput(typeField, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun closeKeyboard() {
        hideKeyboard()
        typePanel.visibility = View.GONE
    }

    /** Buscar: en espejo el texto ya está en el TV, solo falta Enter. Sin IME, se teclea y se envía. */
    private fun submitTyped() {
        if (mirroring()) {
            main.removeCallbacks(pushMirror)
            pushMirror.run()
            main.postDelayed({ send(Keys.ENTER) }, 150)
            return
        }
        val text = typeField.text.toString()
        if (text.isBlank()) { send(Keys.ENTER); return }
        typeOnTv(text)
        typeField.text.clear()
    }

    private var keysHintShown = false

    /** Escribe en el campo enfocado del TV: vía IME (con tildes) o tecla por tecla. */
    private fun typeOnTv(text: String) {
        val s = session ?: return connect()
        val shown = if (text.length > 40) text.take(40) + "…" else text
        when (s.type(text, writeMode)) {
            RemoteSession.TypeMode.IME -> statusText.text = "Escrito en el TV: “$shown”"
            RemoteSession.TypeMode.KEYS -> {
                statusText.text = "Tecleado en el TV: “$shown”"
                if (!keysHintShown) {
                    keysHintShown = true
                    Toast.makeText(this, "Si no aparece, primero abre un buscador en el TV (ej. la lupa de YouTube)", Toast.LENGTH_LONG).show()
                }
            }
        }
        main.removeCallbacks(restoreStatus)
        main.postDelayed(restoreStatus, 4_000)
    }

    private val restoreStatus = Runnable { if (ready) setStatus(Status.OK, getString(R.string.connected)) }

    // ======================================================================
    // Modo de escritura y diagnóstico
    // ======================================================================

    private var imeActiveOnTv = false
    /** Hay texto esperando a que el TV abra su teclado. */
    private var textQueued = false

    private var dictationLanguage: String
        get() = prefs.getString(K_VOICE_LANG, null)?.takeIf { it in Dictation.LANGUAGES } ?: Dictation.defaultLanguage()
        set(v) { prefs.edit().putString(K_VOICE_LANG, v).apply(); refreshModeLabel() }

    /** Mantener el mic del panel: alterna el idioma del dictado (ES/EN). */
    private fun toggleDictationLanguage() {
        val langs = Dictation.LANGUAGES.keys.toList()
        dictationLanguage = langs[(langs.indexOf(dictationLanguage) + 1) % langs.size]
        Toast.makeText(this, "Dictado en " + if (dictationLanguage.startsWith("es")) "español" else "inglés", Toast.LENGTH_SHORT).show()
    }
    private var writeMode: RemoteSession.WriteMode
        get() = RemoteSession.WriteMode.valueOf(prefs.getString(K_WRITE, RemoteSession.WriteMode.AUTO.name)!!)
        set(v) { prefs.edit().putString(K_WRITE, v.name).apply(); refreshModeLabel() }

    /** Toca la etiqueta del panel de teclado para alternar Auto → IME → Teclas. */
    private fun bindWriteMode() {
        imeHint.setOnClickListener {
            val modes = RemoteSession.WriteMode.values()
            writeMode = modes[(writeMode.ordinal + 1) % modes.size]
            Toast.makeText(this, when (writeMode) {
                RemoteSession.WriteMode.AUTO -> "Auto: IME si el TV lo pide, si no teclas"
                RemoteSession.WriteMode.IME -> "IME: con tildes (requiere Gboard en el TV)"
                RemoteSession.WriteMode.KEYS -> "Teclas: letra por letra, sin tildes, cualquier teclado"
            }, Toast.LENGTH_SHORT).show()
        }
        refreshModeLabel()
    }

    private fun refreshModeLabel() {
        val mode = when (writeMode) {
            RemoteSession.WriteMode.AUTO -> "Auto"
            RemoteSession.WriteMode.IME -> "IME"
            RemoteSession.WriteMode.KEYS -> "Teclas"
        }
        imeHint.text = "Modo: $mode ⇄ · Voz ${Dictation.LANGUAGES[dictationLanguage]}" +
            when {
                imeActiveOnTv -> " · TV listo"
                textQueued -> " · abre el buscador del TV"
                else -> ""
            }
    }

    private val logLines = ArrayDeque<String>()
    private val timeFmt = java.text.SimpleDateFormat("HH:mm:ss", Locale.US)

    private fun log(line: String) {
        logLines.addLast("${timeFmt.format(java.util.Date())} $line")
        while (logLines.size > 200) logLines.removeFirst()
    }

    /** Mantén presionado el nombre del TV: qué anuncia el TV y cada mensaje enviado/recibido. */
    private fun showDiagnostics() {
        val s = session
        val header = buildString {
            append("TV: ${tvName.text} (${host})\n")
            append("Conectado: ${s != null}\n")
            if (s != null) {
                append("TV anuncia: ${Remote.featureNames(s.tvFeatures)} (code1=${s.tvFeatures})\n")
                append("Activo: ${Remote.featureNames(s.features)}\n")
                append("Campo IME activo: ${s.imeActive} · texto: \"${s.fieldText}\"\n")
            }
            append("Modo de escritura: ${writeMode}\n\n")
        }
        val body = header + logLines.joinToString("\n").ifEmpty { "(sin mensajes aún)" }
        val text = TextView(this).apply {
            setText(body)
            setTextIsSelectable(true)
            typeface = android.graphics.Typeface.MONOSPACE
            textSize = 11f
            setTextColor(0xFFDDDDDD.toInt())
            setPadding(dp(16), dp(8), dp(16), dp(8))
        }
        AlertDialog.Builder(this)
            .setTitle("Diagnóstico")
            .setView(android.widget.ScrollView(this).apply { addView(text) })
            .setPositiveButton("Copiar") { _, _ ->
                getSystemService(android.content.ClipboardManager::class.java)
                    .setPrimaryClip(android.content.ClipData.newPlainText("diagnostico", body))
                Toast.makeText(this, "Copiado", Toast.LENGTH_SHORT).show()
            }
            .setNeutralButton("Limpiar") { _, _ -> logLines.clear() }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ======================================================================
    // Utilidades
    // ======================================================================

    private enum class Status { OK, CONNECTING, OFFLINE }

    private fun setStatus(status: Status, text: String) {
        val color = when (status) {
            Status.OK -> getColor(R.color.ok)
            Status.CONNECTING -> getColor(R.color.warn)
            Status.OFFLINE -> getColor(R.color.err)
        }
        statusDot.background.mutate().setTint(color)
        statusText.text = if (status == Status.OK && volumeText.isNotEmpty()) "$text · $volumeText" else text
    }

    /** Muestra un resumen corto; el detalle completo (cadena de causas) se ve tocando el estado. */
    private fun fail(summary: String, error: Throwable?) {
        lastError = error
        android.util.Log.w("TvRemote", summary, error)
        setStatus(Status.OFFLINE, "$summary · toca para ver detalle")
    }

    private fun showErrorDetail() {
        val chain = generateSequence(lastError) { it.cause }.take(5)
            .joinToString("\n\n") { "${it.javaClass.simpleName}: ${it.message}" }
        AlertDialog.Builder(this)
            .setTitle("Detalle del error")
            .setMessage(chain + "\n\nSi persiste: en el TV ve a Ajustes → Apps → Apps del sistema → " +
                "Android TV Remote Service → Borrar datos, y vuelve a emparejar.")
            .setPositiveButton("Reintentar") { _, _ -> lastError = null; retries = 0; connect() }
            .setNeutralButton("Nueva identidad") { _, _ ->
                // Regenera la llave del celular: útil si el TV quedó con un emparejamiento a medias
                IdentityStore.reset(this)
                prefs.edit().remove(K_PIN).apply()
                lastError = null
                recreate()
            }
            .setNegativeButton(R.string.change_tv) { _, _ -> confirmChangeTv() }
            .show()
    }

    private fun hideKeyboard() {
        currentFocus?.let { getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    companion object {
        private const val K_HOST = "host"
        private const val K_NAME = "name"
        private const val K_PIN = "server_cert_sha256"
        private const val K_WRITE = "write_mode"
        private const val K_VOICE_LANG = "voice_lang"
        private const val REQ_MIC = 1
        private const val REQ_DICTATE = 2
        private const val REQ_PICK_WALLPAPER = 3
        private const val DICTATE_TO_TV = 0
        private const val DICTATE_TO_FIELD = 1
    }
}

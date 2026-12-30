package dev.davidcevallos.launchertv

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.util.concurrent.Executors

/**
 * Selector y gestor CRUD de fondos:
 *  - Tarjeta "+ Subir fondo" (QR/navegador o USB/SAF).
 *  - OK aplica el fondo y vuelve a Home.
 *  - OK largo sobre un fondo propio abre el menú CRUD: Aplicar, Renombrar, Eliminar.
 *  - OK largo sobre un fondo animado con variantes (estación, clima, día/noche) permite fijar una.
 *  - Botón "Restablecer por defecto" elimina todos los fondos propios y vuelve a degradados en Automático.
 */
class WallpaperActivity : BaseActivity() {

    private val io = Executors.newFixedThreadPool(2)            // miniaturas
    private val previewIo = Executors.newSingleThreadExecutor() // vista previa: no espera detrás de las miniaturas
    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: WallpaperStore
    private lateinit var backdrop: ImageView
    private lateinit var nameView: TextView
    private lateinit var subtitleView: TextView
    private lateinit var row: LinearLayout

    private var previewToken = 0
    private var loadedOnce = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_wallpapers)
        backdrop = findViewById(R.id.backdrop)
        nameView = findViewById(R.id.wpName)
        subtitleView = findViewById(R.id.wpSubtitle)
        row = findViewById(R.id.wpRow)
        store = WallpaperStore(this)
        reloadCatalog()
    }

    override fun onResume() {
        super.onResume()
        if (loadedOnce) reloadCatalog()
        loadedOnce = true
    }

    private fun reloadCatalog() {
        io.execute {
            store.invalidateCache()
            val all = store.all()
            val autoPick = store.autoPick()
            val hasUserFiles = store.files().isNotEmpty()
            main.post { if (!isFinishing && !isDestroyed) populate(all, autoPick, hasUserFiles) }
        }
    }

    private fun populate(all: List<WallpaperItem>, autoPick: WallpaperItem?, hasUserFiles: Boolean) {
        row.removeAllViews()
        val tiles = TileFactory(this)
        val selected = store.selectedId.takeIf { id -> all.any { it.id == id } } ?: WallpaperStore.AUTO
        val tileW = (unzoomedWidthDp() * 0.17f).coerceIn(160f, 240f)
        val gap = dp(24f)
        var focusTarget: android.view.View? = null
        var focusIndex = 0
        val thumbJobs = ArrayList<Triple<Int, WallpaperItem, TileFactory.Tile>>()

        // 1. Tarjeta de acción: Subir fondo propio (QR / celular / USB)
        val uploadTile = tiles.actionTile(getString(R.string.wallpaper_upload_btn), getDrawable(R.drawable.ic_wallpaper), tileW) {
            startActivity(Intent(this, UploadWallpaperActivity::class.java))
        }
        val prevUploadFocus = uploadTile.root.onFocusChangeListener
        uploadTile.root.setOnFocusChangeListener { v, has ->
            prevUploadFocus?.onFocusChange(v, has)
            if (has) {
                nameView.text = getString(R.string.wallpaper_upload_btn)
                subtitleView.text = getString(R.string.wallpaper_upload_desc)
            }
        }
        row.addView(uploadTile.root, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = gap })

        val entries = buildList {
            add(Entry(WallpaperStore.AUTO, getString(R.string.wallpaper_auto), getString(R.string.wallpaper_auto_desc), autoPick))
            all.forEach { add(Entry(it.id, it.name, kindLabel(it), it)) }
        }

        entries.forEachIndexed { index, e ->
            val tile = tiles.mediaTile(e.name, tileW, badge = e.id == selected) { applyWallpaper(e.id, e.name) }
            val live = e.item?.live?.takeIf { it.variants.isNotEmpty() }
            when {
                e.item?.isUserFile == true -> tile.root.setOnLongClickListener { showUserWallpaperMenu(e.item); true }
                live != null -> tile.root.setOnLongClickListener { showVariantMenu(live); true }
            }
            val prevFocus = tile.root.onFocusChangeListener
            tile.root.setOnFocusChangeListener { v, has ->
                prevFocus?.onFocusChange(v, has)
                if (has) showPreview(e)
            }
            row.addView(tile.root, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = gap })
            if (e.id == selected) {
                focusTarget = tile.root
                focusIndex = index
            }
            e.item?.let { item -> thumbJobs += Triple(index, item, tile) }
        }

        // 2. Si existen fondos propios, ofrecer acción "Restablecer por defecto"
        if (hasUserFiles) {
            val resetTile = tiles.actionTile(getString(R.string.wallpaper_reset_btn), getDrawable(R.drawable.ic_close), tileW) {
                confirmResetDefaults()
            }
            val prevResetFocus = resetTile.root.onFocusChangeListener
            resetTile.root.setOnFocusChangeListener { v, has ->
                prevResetFocus?.onFocusChange(v, has)
                if (has) {
                    nameView.text = getString(R.string.wallpaper_reset_btn)
                    subtitleView.text = getString(R.string.wallpaper_reset_desc)
                }
            }
            row.addView(resetTile.root, LinearLayout.LayoutParams(-2, -2).apply { marginEnd = gap })
        }

        thumbJobs.sortedBy { kotlin.math.abs(it.first - focusIndex) }.forEach { (_, item, tile) ->
            loadThumb(item) { bmp -> tile.setImage(BitmapDrawable(resources, bmp)) }
        }
        (focusTarget ?: row.getChildAt(0))?.requestFocus()
    }

    private fun applyWallpaper(id: String, name: String) {
        store.select(id)
        Toast.makeText(this, getString(R.string.wallpaper_applied, name), Toast.LENGTH_SHORT).show()
        finish()
    }

    /** OK largo sobre un fondo animado con variantes: dejar que cambie solo o fijar una. */
    private fun showVariantMenu(live: LiveWallpaper) {
        val options = listOf(getString(R.string.wallpaper_variant_auto)) + live.variants.map { it.name }
        AlertDialog.Builder(this)
            .setTitle(live.name)
            .setItems(options.toTypedArray()) { _, which ->
                val variant = live.variants.getOrNull(which - 1)
                val id = LiveWallpaper.PREFIX + live.id + (variant?.let { ":${it.id}" } ?: "")
                applyWallpaper(id, options[which].takeIf { variant != null }?.let { "${live.name} · $it" } ?: live.name)
            }
            .show()
    }

    /** Menú CRUD sobre un fondo propio (OK largo): Aplicar, Renombrar o Eliminar. */
    private fun showUserWallpaperMenu(item: WallpaperItem) {
        val options = arrayOf(
            getString(R.string.wallpaper_action_apply),
            getString(R.string.wallpaper_action_rename),
            getString(R.string.wallpaper_action_delete),
            getString(android.R.string.cancel),
        )
        AlertDialog.Builder(this)
            .setTitle(item.name)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> applyWallpaper(item.id, item.name)
                    1 -> Dialogs.askText(this, getString(R.string.wallpaper_action_rename), item.name) { newName ->
                        store.rename(item.id, newName)
                        reloadCatalog()
                    }
                    2 -> AlertDialog.Builder(this)
                        .setTitle(getString(R.string.wallpaper_delete_confirm_title))
                        .setMessage(getString(R.string.wallpaper_delete_confirm_msg, item.name))
                        .setPositiveButton(R.string.wallpaper_action_delete) { _, _ ->
                            store.delete(item.id)
                            Toast.makeText(this, getString(R.string.wallpaper_deleted, item.name), Toast.LENGTH_SHORT).show()
                            reloadCatalog()
                        }
                        .setNegativeButton(android.R.string.cancel, null)
                        .show()
                }
            }
            .show()
    }

    private fun confirmResetDefaults() {
        AlertDialog.Builder(this)
            .setTitle(R.string.wallpaper_reset_btn)
            .setMessage(R.string.wallpaper_reset_confirm_msg)
            .setPositiveButton(R.string.wallpaper_reset_confirm_ok) { _, _ ->
                store.resetToDefaults()
                Toast.makeText(this, R.string.wallpaper_reset_done, Toast.LENGTH_SHORT).show()
                reloadCatalog()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        io.shutdownNow()
        previewIo.shutdownNow()
        super.onDestroy()
    }

    private class Entry(val id: String, val name: String, val subtitle: String, val item: WallpaperItem?)

    private fun kindLabel(item: WallpaperItem): String = when (item.kind) {
        WallpaperItem.Kind.PRESET -> getString(R.string.wallpaper_kind_preset)
        WallpaperItem.Kind.IMAGE -> getString(R.string.wallpaper_kind_image)
        WallpaperItem.Kind.VIDEO -> getString(R.string.wallpaper_kind_video)
        WallpaperItem.Kind.LIVE -> item.live!!.run {
            if (variants.isEmpty()) hint else "$hint · ${getString(R.string.wallpaper_variant_hint)}"
        }
    }

    private fun loadThumb(item: WallpaperItem, onLoaded: (Bitmap) -> Unit) {
        io.execute {
            val bmp = store.load(item, 320, 180) ?: return@execute
            main.post { if (!isFinishing && !isDestroyed) onLoaded(bmp) }
        }
    }

    private fun showPreview(e: Entry) {
        nameView.text = e.name
        subtitleView.text = e.subtitle
        val item = e.item ?: return
        val token = ++previewToken
        main.removeCallbacks(previewRunnable)
        previewRunnable = Runnable {
            if (isFinishing || isDestroyed) return@Runnable
            try {
                previewIo.execute {
                    val bmp = store.load(item, 1280, 720) ?: return@execute
                    main.post {
                        if (token != previewToken || isFinishing || isDestroyed) return@post
                        backdrop.setImageBitmap(bmp)
                        backdrop.alpha = 0.2f
                        backdrop.animate().alpha(1f).setDuration(350L).start()
                    }
                }
            } catch (_: java.util.concurrent.RejectedExecutionException) {
            }
        }
        main.postDelayed(previewRunnable, 150L)
    }

    private var previewRunnable = Runnable {}

    private fun dp(v: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()
}

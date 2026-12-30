package dev.davidcevallos.launchertv

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.ImageView
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * Pinta el fondo elegido en [WallpaperStore] (o el del día en modo automático): imágenes y degradados con
 * crossfade entre dos ImageView, y videos en loop (mudos) sobre un [SurfaceView].
 *
 * El video va en un SurfaceView, no en un TextureView: el decodificador de hardware escribe directo a una capa del
 * compositor y la GPU del TV no tiene que copiar ni mezclar cada fotograma (con TextureView el launcher gastaba ~60 %
 * de CPU y dibujaba a ~8 fps). El SurfaceView solo existe mientras el fondo es un video: con una imagen está GONE y
 * no gasta ni decodificador ni memoria. Se vuelve a evaluar en cada onResume; el video se pausa al salir de Home.
 */
class WallpaperRotator(
    private val context: Context,
    private val front: ImageView,
    private val back: ImageView,
    private val video: SurfaceView,
) {
    private val store = WallpaperStore(context)
    private val prefs = LauncherPrefs(context)

    // Elegir fondo (desde el iPhone o la pantalla Fondos) solo guarda la preferencia: aplicarlo al instante.
    private val selectionListener = prefs.onWallpaperChanged { forceReload() }

    // Los fondos animados con variantes siguen al clima y a la hora: si la que toca no cambió, refresh() no hace nada.
    private val weatherListener = prefs.onWeatherChanged { if (visible) refresh() }
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    /** [WallpaperItem.contentKey] de lo que se está mostrando. */
    private var currentKey: String? = null
    private var currentItem: WallpaperItem? = null
    private var currentIsVideo = false
    private var currentBitmap: Bitmap? = null

    private var surface: Surface? = null
    private var player: MediaPlayer? = null
    private var prepared = false
    private var visible = false
    private var pendingVideo: WallpaperItem? = null
    private var videoRetries = 0
    private var lowMemoryStaticFallback = false

    private val midnightTick = Runnable { refresh(); scheduleMidnight() }

    init {
        video.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                surface = holder.surface
                pendingVideo?.let { playVideo(it) }
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                releasePlayer()
                surface = null
                // Al volver a Home la superficie es nueva: hay que reiniciar el video (con una imagen no pasa nada).
                if (currentIsVideo) currentKey = null
            }
        })
    }

    fun start() {
        visible = true
        lowMemoryStaticFallback = false
        refresh()
        scheduleMidnight()
        if (prepared) player?.takeIf { !it.isPlaying }?.start()
    }

    /** Fuerza recargar el catálogo y aplicar el fondo vigente (tras subir, borrar o restablecer). */
    fun forceReload() {
        store.invalidateCache()
        currentKey = null
        if (visible) refresh()
    }

    /** En TVs con poca RAM, libera el decodificador de video y conserva el fotograma estático ligero. */
    fun onTrimMemory(level: Int) {
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL && currentIsVideo) {
            lowMemoryStaticFallback = true
            releasePlayer()
            video.visibility = View.GONE
            val key = currentKey ?: return
            val item = currentItem ?: return
            io.execute {
                val frame = store.load(item, 1280, 720, Bitmap.Config.RGB_565) ?: return@execute
                main.post {
                    if (currentKey == key) showStaticFrame(frame) else frame.recycle()
                }
            }
        }
    }

    fun stop() {
        visible = false
        main.removeCallbacks(midnightTick)
        if (prepared) player?.takeIf { it.isPlaying }?.pause()
    }

    fun release() {
        prefs.unlisten(selectionListener)
        prefs.unlisten(weatherListener)
        stop()
        releasePlayer()
        io.shutdownNow()
    }

    /** Elige el fondo en segundo plano (listar la carpeta es lento en el TV) y lo aplica en el hilo principal. */
    fun refresh() {
        try {
            io.execute {
                val item = store.current() ?: return@execute // sin nada que mostrar se queda el gradiente de fallback
                main.post { if (visible) apply(item) }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            // El launcher se cerró entre medias.
        }
    }

    private fun apply(item: WallpaperItem) {
        if (item.contentKey == currentKey) {
            if (item.isVideo && !lowMemoryStaticFallback && player == null && pendingVideo == null) playVideo(item)
            return
        }
        currentKey = item.contentKey
        currentItem = item
        videoRetries = 0
        if (item.isVideo && !lowMemoryStaticFallback) {
            currentIsVideo = true
            playVideo(item)
        } else {
            currentIsVideo = false
            releasePlayer()
            video.visibility = View.GONE // libera la superficie y el decodificador
            showImage(item)
        }
    }

    // ---------- Imagen ----------

    private fun showImage(item: WallpaperItem) {
        try {
            io.execute {
                val bmp = store.load(
                    item, LauncherConfig.MAX_WALLPAPER_W, LauncherConfig.MAX_WALLPAPER_H,
                    if (item.kind == WallpaperItem.Kind.PRESET) Bitmap.Config.ARGB_8888 else Bitmap.Config.RGB_565,
                ) ?: return@execute
                main.post {
                    if (currentKey != item.contentKey) { bmp.recycle(); return@post }
                    crossfadeImage(bmp)
                }
            }
        } catch (_: java.util.concurrent.RejectedExecutionException) {
        }
    }

    private fun crossfadeImage(bmp: Bitmap) {
        val old = currentBitmap
        currentBitmap = bmp
        back.animate().cancel()
        back.setImageBitmap(bmp)
        back.alpha = 0f
        back.animate().alpha(1f).setDuration(LauncherConfig.CROSSFADE_MS).withEndAction {
            front.setImageBitmap(bmp)
            back.setImageDrawable(null)
            back.alpha = 0f
            if (old != null && old !== bmp && !old.isRecycled) old.recycle()
        }.start()
    }

    private fun showStaticFrame(bmp: Bitmap) {
        val old = currentBitmap
        currentBitmap = bmp
        front.setImageBitmap(bmp)
        if (old != null && old !== bmp && !old.isRecycled) old.recycle()
    }

    // ---------- Video ----------

    private fun playVideo(item: WallpaperItem) {
        // Mantener el primer fotograma visible hasta que el decodificador pinte el primer frame real (evita flash negro).
        if (currentBitmap == null) {
            io.execute {
                val poster = store.load(item, 1280, 720, Bitmap.Config.RGB_565) ?: return@execute
                main.post {
                    if (currentKey == item.contentKey && !prepared) showStaticFrame(poster) else poster.recycle()
                }
            }
        }

        val s = surface
        if (s == null) {
            pendingVideo = item
            video.visibility = View.VISIBLE // al hacerse visible el sistema crea la superficie -> surfaceCreated
            return
        }
        pendingVideo = null
        releasePlayer()

        val mp = MediaPlayer()
        player = mp
        try {
            mp.setSurface(s)
            setSource(mp, item)
            mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING) // center-crop sin matrices
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.setOnInfoListener { _, what, _ ->
                if (what == MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START) {
                    // Ya se dibuja el video: ahora sí liberamos el bitmap estático para ahorrar RAM.
                    front.setImageDrawable(null)
                    currentBitmap?.takeIf { !it.isRecycled }?.recycle()
                    currentBitmap = null
                }
                false
            }
            mp.setOnPreparedListener {
                prepared = true
                if (visible) it.start()
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "video error what=$what extra=$extra (${item.id})")
                videoFailed(item)
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "video no se pudo abrir (${item.id})", e)
            videoFailed(item)
        }
    }

    private fun setSource(mp: MediaPlayer, item: WallpaperItem) {
        if (item.asset == null) {
            mp.setDataSource(item.file!!.absolutePath)
            return
        }
        // Los .mp4 van sin comprimir dentro del APK: se leen directo, sin copiarlos al almacenamiento.
        context.assets.openFd("live/${item.asset}.mp4").use { mp.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
    }

    /** Otra app puede tener ocupado el decodificador justo al volver a Home: se reintenta unas veces. */
    private fun videoFailed(item: WallpaperItem) {
        releasePlayer()
        if (videoRetries++ < 3) {
            main.postDelayed({
                if (visible && currentKey == item.contentKey && player == null) playVideo(item)
            }, 1_500L)
        }
    }

    private fun releasePlayer() {
        prepared = false
        player?.run {
            setOnPreparedListener(null)
            setOnInfoListener(null)
            setOnErrorListener(null)
            runCatching { stop() }
            release()
        }
        player = null
    }

    // ---------- Utilidades ----------

    private fun scheduleMidnight() {
        main.removeCallbacks(midnightTick)
        val next = Calendar.getInstance().apply {
            add(Calendar.DAY_OF_YEAR, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        main.postDelayed(midnightTick, next.timeInMillis - System.currentTimeMillis() + 2_000)
    }

    private companion object {
        const val TAG = "WallpaperRotator"
    }
}

package dev.davidcevallos.launchertv

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.StatFs
import java.io.File
import java.io.InputStream
import java.security.SecureRandom

/**
 * Pipeline unificado de importación de fondos (usado por el servidor HTTP local, TV Remote y SAF).
 * Valida magic bytes, cuota/espacio libre, redimensiona imágenes (eliminando EXIF) y verifica
 * duración, resolución y códec hardware de videos cortos antes de guardarlos en almacenamiento interno.
 */
class WallpaperImporter(private val context: Context) {

    sealed class Result {
        data class Success(val item: WallpaperItem) : Result()
        data class Error(val httpCode: Int, val message: String) : Result()
    }

    private val store = WallpaperStore(context)
    private val rng = SecureRandom()

    /**
     * Importa un stream leyendo como máximo [maxBytes] a un archivo temporal en caché.
     * [displayName] se usa solo como etiqueta amigable; el nombre en disco siempre es generado localmente.
     */
    fun importStream(input: InputStream, displayName: String?, declaredLength: Long = -1L): Result {
        val maxOverall = maxOf(LauncherConfig.MAX_IMAGE_UPLOAD_BYTES, LauncherConfig.MAX_VIDEO_UPLOAD_BYTES)
        if (declaredLength > maxOverall) {
            return Result.Error(413, "El archivo supera el límite máximo permitido (${maxOverall / (1024 * 1024)} MB).")
        }
        val quotaError = checkStorageSpace(declaredLength.coerceAtLeast(0L))
        if (quotaError != null) return quotaError

        val tmp = File(context.cacheDir, "upload_${System.currentTimeMillis()}_${rng.nextInt(10_000)}.tmp")
        return try {
            val totalRead = copyWithLimit(input, tmp, maxOverall)
            if (totalRead < 0L) {
                return Result.Error(413, "El archivo supera el límite de ${maxOverall / (1024 * 1024)} MB.")
            }
            if (totalRead < 16L) {
                return Result.Error(400, "El archivo recibido está vacío o incompleto.")
            }
            processTempFile(tmp, displayName)
        } catch (e: Exception) {
            Result.Error(500, "Error procesando archivo: ${e.message ?: "desconocido"}")
        } finally {
            runCatching { tmp.delete() }
        }
    }

    private fun processTempFile(tmp: File, displayName: String?): Result {
        val header = ByteArray(16)
        val n = tmp.inputStream().use { it.read(header) }
        if (n < 12) return Result.Error(415, "Formato de archivo no reconocido.")

        return when (val kind = detectKind(header)) {
            MediaKind.JPEG, MediaKind.PNG, MediaKind.WEBP, MediaKind.HEIF -> importImage(tmp, kind, displayName)
            MediaKind.MP4, MediaKind.WEBM -> importVideo(tmp, kind, displayName)
            MediaKind.UNKNOWN -> Result.Error(415, "Formato no soportado. Usa JPG, PNG, WebP, MP4 o WebM.")
        }
    }

    private fun importImage(tmp: File, kind: MediaKind, displayName: String?): Result {
        if (tmp.length() > LauncherConfig.MAX_IMAGE_UPLOAD_BYTES) {
            return Result.Error(413, "La imagen supera los ${LauncherConfig.MAX_IMAGE_UPLOAD_BYTES / (1024 * 1024)} MB.")
        }
        if (kind == MediaKind.HEIF && Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            return Result.Error(415, "Este TV (Android < 9) no decodifica HEIC. Convierte a JPG o usa Safari en modo compatible.")
        }

        val lowRam = isLowRamDevice()
        val maxW = if (lowRam) 1280 else LauncherConfig.MAX_WALLPAPER_W
        val maxH = if (lowRam) 720 else LauncherConfig.MAX_WALLPAPER_H

        val decoded = try {
            decodeScaledImage(tmp, kind, maxW, maxH)
        } catch (e: OutOfMemoryError) {
            return Result.Error(422, "Imagen demasiado pesada para la memoria del TV. Reduce su resolución.")
        } ?: return Result.Error(422, "No se pudo leer la imagen (archivo dañado o demasiado grande).")

        val oriented = applyExifOrientation(tmp, decoded)
        val finalBmp = fitInside(oriented, maxW, maxH)
        if (oriented !== decoded && !decoded.isRecycled) decoded.recycle()
        if (finalBmp !== oriented && !oriented.isRecycled) oriented.recycle()

        val idName = "wp_${System.currentTimeMillis()}_${rng.nextInt(9000) + 1000}.jpg"
        val dest = File(store.dir, idName)
        return try {
            dest.outputStream().use { out ->
                // Re-comprimir a JPEG elimina automáticamente metadatos EXIF (ubicación GPS, modelo de cámara).
                if (!finalBmp.compress(Bitmap.CompressFormat.JPEG, 85, out)) {
                    dest.delete()
                    return Result.Error(500, "No se pudo guardar la imagen procesada.")
                }
            }
            val itemId = "file:$idName"
            val cleanLabel = sanitizeDisplayName(displayName)
            if (cleanLabel != null) store.rename(itemId, cleanLabel)
            store.invalidateCache()
            val saved = store.files().firstOrNull { it.id == itemId }
                ?: WallpaperItem(itemId, cleanLabel ?: idName, WallpaperItem.Kind.IMAGE, file = dest)
            Result.Success(saved)
        } finally {
            if (!finalBmp.isRecycled) finalBmp.recycle()
        }
    }

    private fun importVideo(tmp: File, kind: MediaKind, displayName: String?): Result {
        if (tmp.length() > LauncherConfig.MAX_VIDEO_UPLOAD_BYTES) {
            return Result.Error(413, "El video supera los ${LauncherConfig.MAX_VIDEO_UPLOAD_BYTES / (1024 * 1024)} MB.")
        }

        // 1. Validar duración, resolución y capacidad de decodificar al menos un fotograma.
        val retriever = MediaMetadataRetriever()
        val durationMs: Long
        val width: Int
        val height: Int
        val sampleFrame: Bitmap?
        try {
            retriever.setDataSource(tmp.absolutePath)
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)
            if (hasVideo != "yes") {
                return Result.Error(422, "El archivo no contiene pista de video válida.")
            }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            if (durationMs <= 0L || durationMs > LauncherConfig.MAX_VIDEO_DURATION_MS) {
                val maxSec = LauncherConfig.MAX_VIDEO_DURATION_MS / 1000
                return Result.Error(422, "El video debe durar como máximo $maxSec segundos (duración detectada: ${durationMs / 1000} s).")
            }
            if (maxOf(width, height) > 1920 || minOf(width, height) > 1080) {
                return Result.Error(422, "Resolución ${width}×${height} no admitida. Usa videos de máximo 1080p para fluidez en el TV.")
            }
            sampleFrame = retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        } catch (e: Exception) {
            return Result.Error(422, "No se pudo leer el video: ${e.message ?: "formato incompatible"}.")
        } finally {
            runCatching { retriever.release() }
        }
        if (sampleFrame == null) {
            return Result.Error(422, "El TV no pudo decodificar este video. Usa MP4 (H.264) de hasta 1080p.")
        }
        sampleFrame.recycle()

        // 2. Validar que el códec de video sea soportado por el decodificador del TV.
        val codecMime = extractVideoMime(tmp)
        if (codecMime != null && !hasDecoderFor(codecMime)) {
            return Result.Error(
                415,
                "Códec $codecMime no soportado por este TV. En iPhone elige Opciones → Más compatible (H.264/MP4).",
            )
        }

        val ext = if (kind == MediaKind.WEBM) "webm" else "mp4"
        val idName = "wp_${System.currentTimeMillis()}_${rng.nextInt(9000) + 1000}.$ext"
        val dest = File(store.dir, idName)
        tmp.inputStream().use { input -> dest.outputStream().use { output -> input.copyTo(output) } }

        val itemId = "file:$idName"
        val cleanLabel = sanitizeDisplayName(displayName)
        if (cleanLabel != null) store.rename(itemId, cleanLabel)
        store.invalidateCache()
        val saved = store.files().firstOrNull { it.id == itemId }
            ?: WallpaperItem(itemId, cleanLabel ?: idName, WallpaperItem.Kind.VIDEO, file = dest)
        // Precargar miniatura en caché para evitar bloqueos al abrir Fondos
        store.load(saved, 320, 180)
        return Result.Success(saved)
    }

    private fun checkStorageSpace(incomingBytes: Long): Result.Error? {
        val currentUsage = store.totalUserBytes()
        if (currentUsage + incomingBytes > LauncherConfig.MAX_WALLPAPER_QUOTA_BYTES) {
            val maxMb = LauncherConfig.MAX_WALLPAPER_QUOTA_BYTES / (1024 * 1024)
            return Result.Error(507, "Cuota de fondos llena ($maxMb MB). Borra algún fondo antiguo primero.")
        }
        val freeBytes = runCatching { StatFs(store.dir.absolutePath).availableBytes }.getOrDefault(Long.MAX_VALUE)
        if (freeBytes - incomingBytes < LauncherConfig.MIN_FREE_DISK_BYTES) {
            return Result.Error(507, "Poco espacio libre en el TV. Libera almacenamiento o borra fondos existentes.")
        }
        return null
    }

    private fun copyWithLimit(input: InputStream, dest: File, maxBytes: Long): Long {
        val buf = ByteArray(16 * 1024)
        var total = 0L
        dest.outputStream().use { out ->
            while (true) {
                val read = input.read(buf)
                if (read < 0) break
                total += read
                if (total > maxBytes) return -1L
                out.write(buf, 0, read)
            }
        }
        return total
    }

    private fun decodeScaledImage(file: File, kind: MediaKind, maxW: Int, maxH: Int): Bitmap? {
        if (kind == MediaKind.HEIF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val src = ImageDecoder.createSource(file)
            return ImageDecoder.decodeBitmap(src) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val w = info.size.width
                val h = info.size.height
                if (w > maxW || h > maxH) {
                    val scale = minOf(maxW.toFloat() / w, maxH.toFloat() / h)
                    decoder.setTargetSize((w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1))
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        if (bounds.outWidth > 12_000 || bounds.outHeight > 12_000) return null

        var sample = 1
        while (bounds.outWidth / (sample * 2) >= maxW && bounds.outHeight / (sample * 2) >= maxH) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun applyExifOrientation(file: File, bmp: Bitmap): Bitmap {
        val orientation = runCatching {
            ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
            else -> return bmp
        }
        return runCatching { Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true) }.getOrDefault(bmp)
    }

    private fun fitInside(bmp: Bitmap, maxW: Int, maxH: Int): Bitmap {
        if (bmp.width <= maxW && bmp.height <= maxH) return bmp
        val scale = minOf(maxW.toFloat() / bmp.width, maxH.toFloat() / bmp.height)
        val targetW = (bmp.width * scale).toInt().coerceAtLeast(1)
        val targetH = (bmp.height * scale).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bmp, targetW, targetH, true)
    }

    private fun extractVideoMime(file: File): String? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            for (i in 0 until extractor.trackCount) {
                val mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("video/")) return mime
            }
            null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { extractor.release() }
        }
    }

    private fun hasDecoderFor(mime: String): Boolean = runCatching {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { info ->
            !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    }.getOrDefault(true)

    private fun isLowRamDevice(): Boolean =
        (context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.isLowRamDevice == true

    private fun sanitizeDisplayName(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val base = raw.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.')
        return base.replace(Regex("[^\\p{L}\\p{N} _-]"), " ").replace(Regex("\\s+"), " ").trim()
            .take(36)
            .takeIf { it.isNotBlank() }
    }

    private enum class MediaKind { JPEG, PNG, WEBP, HEIF, MP4, WEBM, UNKNOWN }

    /** Detección estricta por magic bytes (nunca confiar solo en la extensión o Content-Type del cliente). */
    private fun detectKind(h: ByteArray): MediaKind {
        fun u(i: Int) = h[i].toInt() and 0xFF
        if (u(0) == 0xFF && u(1) == 0xD8 && u(2) == 0xFF) return MediaKind.JPEG
        if (u(0) == 0x89 && u(1) == 0x50 && u(2) == 0x4E && u(3) == 0x47) return MediaKind.PNG
        if (u(0) == 0x52 && u(1) == 0x49 && u(2) == 0x46 && u(3) == 0x46 &&
            u(8) == 0x57 && u(9) == 0x45 && u(10) == 0x42 && u(11) == 0x50
        ) return MediaKind.WEBP
        if (u(0) == 0x1A && u(1) == 0x45 && u(2) == 0xDF && u(3) == 0xA3) return MediaKind.WEBM
        if (u(4) == 0x66 && u(5) == 0x74 && u(6) == 0x79 && u(7) == 0x70) { // "ftyp"
            val brand = String(h, 8, 4, Charsets.US_ASCII).lowercase()
            if (brand in setOf("heic", "heix", "hevc", "hevx", "mif1", "msf1", "avif")) return MediaKind.HEIF
            return MediaKind.MP4
        }
        return MediaKind.UNKNOWN
    }
}

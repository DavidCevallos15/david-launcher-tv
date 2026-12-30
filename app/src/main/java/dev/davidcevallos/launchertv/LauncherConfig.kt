package dev.davidcevallos.launchertv

/**
 * Configuración fija. Lo que el usuario cambia desde el TV (fondo elegido,
 * apps fijadas en el dock) vive en [LauncherPrefs].
 */
object LauncherConfig {

    /**
     * Servicios sugeridos en el dock la primera vez, agrupados por variantes de paquete según fabricante/región.
     * Se elige a lo sumo una variante instalada por grupo para no duplicar la misma plataforma.
     */
    val defaultDockGroups: List<List<String>> = listOf(
        listOf("com.netflix.ninja", "com.netflix.mediaclient"),                                      // Netflix
        listOf("com.google.android.youtube.tv", "com.google.android.youtube", "com.liskovsoft.smarttubetv.beta", "com.teamsmart.videomanager.tv"), // YouTube / SmartTube
        listOf("com.google.android.youtube.tvunplugged"),                                            // YouTube TV
        listOf("com.disney.disneyplus", "in.startv.hotstar"),                                        // Disney+
        listOf("com.amazon.amazonvideo.livingroom", "com.amazon.avod", "com.amazon.avod.thirdpartyclient"), // Prime Video
        listOf("com.wbd.stream", "com.hbo.hbonow", "com.hbo.android.app"),                           // Max / HBO
        listOf("com.apple.atve.androidtv.appletv", "com.apple.atve.sony.appletv", "com.apple.atve.amazon.appletv"), // Apple TV
        listOf("com.spotify.tv.android", "com.spotify.music"),                                       // Spotify
        listOf("com.cbs.ott", "com.paramount.plus"),                                                 // Paramount+
        listOf("com.plexapp.android"),                                                               // Plex
        listOf("org.xbmc.kodi"),                                                                     // Kodi
        listOf("org.videolan.vlc"),                                                                  // VLC
        listOf("tv.twitch.android.app"),                                                             // Twitch
        listOf("com.crunchyroll.crunchyroid"),                                                       // Crunchyroll
        listOf("tv.pluto.android"),                                                                  // Pluto TV
    )

    /** Lista plana de candidatos por defecto (compatibilidad). */
    val defaultDockCandidates: List<String> = defaultDockGroups.flatten()

    /** Máximo de apps del dock cuando se usa la lista por defecto. */
    const val DEFAULT_DOCK_MAX = 8

    /** Carpeta (dentro del almacenamiento propio de la app) de donde se leen los fondos. */
    const val WALLPAPER_DIR = "wallpapers"

    val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp")
    val VIDEO_EXT = setOf("mp4", "webm", "mkv")

    /** Duración del crossfade al cambiar de fondo. */
    const val CROSSFADE_MS = 1_400L

    /** Resolución objetivo al decodificar: nunca más que el panel, para no gastar RAM. */
    const val MAX_WALLPAPER_W = 1920
    const val MAX_WALLPAPER_H = 1080

    /** Ancho del primer fotograma de los fondos animados (assets/live/x.webp, lo exporta live-wallpapers). */
    const val LIVE_POSTER_W = 1280

    /** Límites de seguridad y memoria para subida de fondos propios. */
    const val MAX_IMAGE_UPLOAD_BYTES = 15L * 1024 * 1024
    const val MAX_VIDEO_UPLOAD_BYTES = 40L * 1024 * 1024
    const val MAX_VIDEO_DURATION_MS = 30_000L
    const val MAX_WALLPAPER_QUOTA_BYTES = 500L * 1024 * 1024
    const val MIN_FREE_DISK_BYTES = 150L * 1024 * 1024
    const val UPLOAD_DEFAULT_PORT = 8765
}

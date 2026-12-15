package dev.davidcevallos.tvremote.ui

import android.content.Context
import dev.davidcevallos.tvremote.core.Keys
import org.json.JSONArray
import org.json.JSONObject

/**
 * Acceso directo configurable en la barra inferior de TV Remote.
 * Puede enviar una tecla del sistema ([keyCode]) o abrir una app mediante enlaces y paquetes en orden de prioridad.
 */
data class RemoteShortcut(
    val id: String,
    val label: String,
    val links: List<String> = emptyList(),
    val packages: List<String> = emptyList(),
    val keyCode: Int? = null,
)

/**
 * Catálogo y persistencia de accesos directos de TV Remote.
 * Permite activar/desactivar, reordenar, añadir accesos personalizados y restablecer valores por defecto.
 */
class ShortcutStore(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("tv_shortcuts", Context.MODE_PRIVATE)

    fun load(): MutableList<RemoteShortcut> {
        val raw = prefs.getString(KEY_LIST, null) ?: return defaultActive().toMutableList()
        return parse(raw)?.takeIf { it.isNotEmpty() } ?: defaultActive().toMutableList()
    }

    fun save(list: List<RemoteShortcut>) {
        val arr = JSONArray()
        list.forEach { s ->
            val obj = JSONObject()
                .put("id", s.id)
                .put("label", s.label)
                .put("links", JSONArray(s.links))
                .put("packages", JSONArray(s.packages))
            if (s.keyCode != null) obj.put("key", s.keyCode)
            arr.put(obj)
        }
        prefs.edit().putString(KEY_LIST, arr.toString()).apply()
    }

    fun reset(): MutableList<RemoteShortcut> {
        prefs.edit().remove(KEY_LIST).apply()
        return defaultActive().toMutableList()
    }

    private fun parse(raw: String): MutableList<RemoteShortcut>? = runCatching {
        val arr = JSONArray(raw)
        MutableList(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            val linksArr = o.optJSONArray("links")
            val pkgsArr = o.optJSONArray("packages")
            RemoteShortcut(
                id = o.getString("id"),
                label = o.getString("label"),
                links = if (linksArr != null) List(linksArr.length()) { linksArr.getString(it) } else emptyList(),
                packages = if (pkgsArr != null) List(pkgsArr.length()) { pkgsArr.getString(it) } else emptyList(),
                keyCode = if (o.has("key")) o.getInt("key") else null,
            )
        }
    }.getOrNull()

    companion object {
        private const val KEY_LIST = "shortcuts_v1"

        /**
         * Catálogo completo de accesos disponibles.
         * Orden de enlaces: deep link HTTPS primero (el más compatible con Android TV Remote Service en TCL/Google TV),
         * seguido por market://launch y paquetes alternativos.
         */
        val CATALOG: List<RemoteShortcut> = listOf(
            RemoteShortcut(
                id = "youtube",
                label = "YouTube",
                links = listOf("https://www.youtube.com", "vnd.youtube://", "market://launch?id=com.google.android.youtube.tv"),
                packages = listOf("com.google.android.youtube.tv", "com.google.android.youtube"),
            ),
            RemoteShortcut(
                id = "netflix",
                label = "Netflix",
                links = listOf("https://www.netflix.com", "nflx://www.netflix.com/", "market://launch?id=com.netflix.ninja"),
                packages = listOf("com.netflix.ninja", "com.netflix.mediaclient"),
            ),
            RemoteShortcut(
                id = "disney",
                label = "Disney+",
                links = listOf("https://www.disneyplus.com", "disneyplus://", "market://launch?id=com.disney.disneyplus"),
                packages = listOf("com.disney.disneyplus"),
            ),
            RemoteShortcut(
                id = "prime",
                label = "Prime Video",
                links = listOf("https://app.primevideo.com", "https://www.primevideo.com", "market://launch?id=com.amazon.amazonvideo.livingroom"),
                packages = listOf("com.amazon.amazonvideo.livingroom", "com.amazon.avod", "com.amazon.avod.thirdpartyclient"),
            ),
            RemoteShortcut(
                id = "max",
                label = "Max",
                links = listOf("https://play.max.com", "market://launch?id=com.wbd.stream"),
                packages = listOf("com.wbd.stream", "com.hbo.hbonow"),
            ),
            RemoteShortcut(
                id = "spotify",
                label = "Spotify",
                links = listOf("https://open.spotify.com", "spotify://", "market://launch?id=com.spotify.tv.android"),
                packages = listOf("com.spotify.tv.android", "com.spotify.music"),
            ),
            RemoteShortcut(
                id = "appletv",
                label = "Apple TV",
                links = listOf("https://tv.apple.com", "market://launch?id=com.apple.atve.androidtv.appletv"),
                packages = listOf("com.apple.atve.androidtv.appletv", "com.apple.atve.sony.appletv"),
            ),
            RemoteShortcut(
                id = "twitch",
                label = "Twitch",
                links = listOf("https://www.twitch.tv", "twitch://", "market://launch?id=tv.twitch.android.app"),
                packages = listOf("tv.twitch.android.app"),
            ),
            RemoteShortcut(
                id = "plex",
                label = "Plex",
                links = listOf("plex://", "market://launch?id=com.plexapp.android"),
                packages = listOf("com.plexapp.android"),
            ),
            RemoteShortcut(
                id = "crunchyroll",
                label = "Crunchyroll",
                links = listOf("https://www.crunchyroll.com", "market://launch?id=com.crunchyroll.crunchyroid"),
                packages = listOf("com.crunchyroll.crunchyroid"),
            ),
            RemoteShortcut(id = "input", label = "Entrada", keyCode = Keys.TV_INPUT),
            RemoteShortcut(id = "settings", label = "Ajustes", keyCode = Keys.SETTINGS),
        )

        fun defaultActive(): List<RemoteShortcut> =
            CATALOG.filter { it.id in setOf("youtube", "netflix", "disney", "prime", "spotify", "input", "settings") }
    }
}

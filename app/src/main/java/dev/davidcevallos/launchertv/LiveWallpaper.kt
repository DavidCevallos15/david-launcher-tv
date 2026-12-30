package dev.davidcevallos.launchertv

import android.content.Context
import java.util.Calendar

/**
 * Fondos animados que vienen con la app: bucles H.264 generados por código en `live-wallpapers/` y guardados en
 * `assets/live/<archivo>.mp4`, con su primer fotograma en `<archivo>.webp`.
 *
 * Son video y no shaders en vivo a propósito: el decodificador de hardware del TV los reproduce sin tocar la GPU.
 * Los que tienen variantes eligen sola la que toca (mes, clima, día o noche), salvo que el usuario fije una.
 */
class LiveWallpaper(
    val id: String,
    val name: String,
    val hint: String,
    val variants: List<Variant> = emptyList(),
    private val pick: (Context) -> String = { "" },
) {
    class Variant(val id: String, val name: String)

    /** Archivo (sin extensión) que hay que mostrar ahora. [fixed] = variante fijada por el usuario, o null. */
    fun asset(context: Context, fixed: String?): String = when {
        variants.isEmpty() -> id
        else -> "${id}_${fixed ?: pick(context)}"
    }

    companion object {
        const val PREFIX = "live:"
        private const val WEATHER_MAX_AGE_MS = 3 * 3_600_000L

        val ALL = listOf(
            LiveWallpaper("koi", "Estanque koi", "Animado"),
            LiveWallpaper("lluvia", "Ventana con lluvia", "Animado"),
            LiveWallpaper(
                "papel", "Paisaje de papel", "Animado · cambia con el mes",
                listOf(
                    Variant("primavera", "Primavera"), Variant("verano", "Verano"),
                    Variant("otono", "Otoño"), Variant("invierno", "Invierno"),
                ),
            ) { season(Calendar.getInstance().get(Calendar.MONTH)) },
            LiveWallpaper(
                "lana", "Suéter de lana", "Animado · cambia con tu clima",
                listOf(Variant("sol", "Sol"), Variant("lluvia", "Lluvia"), Variant("nieve", "Nieve")),
            ) { knit(recentWeather(it)) },
            LiveWallpaper("dalia", "Dalia que respira", "Animado · inhala cuando se abre, exhala cuando se cierra"),
            LiveWallpaper(
                "plastilina", "Plastilina", "Animado · de noche se duerme",
                listOf(Variant("dia", "Despierto"), Variant("noche", "Dormido")),
            ) { if (isDay(it)) "dia" else "noche" },
        )

        /** Interpreta `live:<id>` o `live:<id>:<variante>`; null si no existe. */
        fun parse(itemId: String): Pair<LiveWallpaper, String?>? {
            if (!itemId.startsWith(PREFIX)) return null
            val parts = itemId.removePrefix(PREFIX).split(':')
            val live = ALL.firstOrNull { it.id == parts[0] } ?: return null
            val variant = parts.getOrNull(1) ?: return live to null
            return if (live.variants.any { it.id == variant }) live to variant else null
        }

        private fun season(month: Int): String = when (month) {
            Calendar.MARCH, Calendar.APRIL, Calendar.MAY -> "primavera"
            Calendar.JUNE, Calendar.JULY, Calendar.AUGUST -> "verano"
            Calendar.SEPTEMBER, Calendar.OCTOBER, Calendar.NOVEMBER -> "otono"
            else -> "invierno"
        }

        private fun knit(w: Weather?): String =
            when (w?.let { WeatherRepository.iconKind(it.code, it.isDay) }) {
                WeatherIconView.Kind.RAIN, WeatherIconView.Kind.STORM -> "lluvia"
                WeatherIconView.Kind.SNOW -> "nieve"
                else -> "sol"
            }

        private fun isDay(context: Context): Boolean =
            recentWeather(context)?.isDay ?: (Calendar.getInstance().get(Calendar.HOUR_OF_DAY) in 6..18)

        /** Un clima de hace muchas horas (TV apagado, sin Internet) no sirve para saber si llueve o es de noche. */
        private fun recentWeather(context: Context): Weather? =
            WeatherRepository(context).cached()
                ?.takeIf { System.currentTimeMillis() - it.fetchedAt < WEATHER_MAX_AGE_MS }
    }
}

package com.chamo.controller.remote

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.chamo.controller.R
import com.chamo.controller.protocol.api.TvApp

/**
 * Catalogo de apps de Android TV que el usuario puede anadir a su mando.
 *
 * Existe porque el protocolo no permite preguntarle a la TV que tiene instalado, asi
 * que la unica alternativa seria pedirle al usuario que escriba nombres de paquete a
 * mano, que es justo lo que nadie sabe de memoria.
 *
 * Ojo con los paquetes: la version para TV no es la del movil (YouTube acaba en `.tv`
 * y Netflix es `ninja`), y usar el del movil no lanza nada.
 */
data class CatalogEntry(
    val id: String,
    val name: String,
    val color: Color,
    /** Glifo de la marca; null cuando no hay y toca dibujar el monograma. */
    @DrawableRes val icon: Int? = null,
)

object AppCatalog {

    val entries: List<CatalogEntry> = listOf(
        CatalogEntry(
            "com.google.android.youtube.tv", "YouTube", Color(0xFFFF0000), R.drawable.ic_app_youtube,
        ),
        CatalogEntry(
            "com.netflix.ninja", "Netflix", Color(0xFFE50914), R.drawable.ic_app_netflix,
        ),
        CatalogEntry(
            "com.amazon.amazonvideo.livingroom", "Prime Video", Color(0xFF00A8E1),
            R.drawable.ic_app_prime_video,
        ),
        // Disney+ se quedo sin glifo: Simple Icons lo retiro por peticion de marca.
        CatalogEntry("com.disney.disneyplus", "Disney+", Color(0xFF113CCF)),
        CatalogEntry(
            "com.spotify.tv.android", "Spotify", Color(0xFF1DB954), R.drawable.ic_app_spotify,
        ),
        CatalogEntry("com.plexapp.android", "Plex", Color(0xFFE5A00D), R.drawable.ic_app_plex),
        CatalogEntry("tv.twitch.android.app", "Twitch", Color(0xFF9146FF), R.drawable.ic_app_twitch),
        CatalogEntry("com.hbo.hbonow", "HBO Max", Color(0xFF991EEB), R.drawable.ic_app_hbo_max),
        CatalogEntry(
            "com.movistarplus.androidtv", "Movistar+", Color(0xFF019DF4),
            R.drawable.ic_app_movistar_plus,
        ),
        CatalogEntry(
            "com.google.android.videos", "Google TV", Color(0xFF4285F4),
            R.drawable.ic_app_google_tv,
        ),
        CatalogEntry(
            "com.google.android.play.games", "Play Juegos", Color(0xFF0F9D58),
            R.drawable.ic_app_play_games,
        ),
        CatalogEntry("org.xbmc.kodi", "Kodi", Color(0xFF17B2E7), R.drawable.ic_app_kodi),
        CatalogEntry(
            "com.apple.atve.androidtv.appletv", "Apple TV", Color(0xFF333333),
            R.drawable.ic_app_apple_tv,
        ),
        CatalogEntry(
            "com.crunchyroll.crunchyroid", "Crunchyroll", Color(0xFFF47521),
            R.drawable.ic_app_crunchyroll,
        ),
    )

    /** Color de marca si la app esta en el catalogo; si no, uno estable a partir del id. */
    fun colorOf(app: TvApp): Color =
        entries.firstOrNull { it.id == app.id }?.color ?: fallbackColor(app.id)

    /** Glifo de la marca, o null si hay que caer al monograma. */
    @DrawableRes
    fun iconOf(app: TvApp): Int? = entries.firstOrNull { it.id == app.id }?.icon

    /** Letra del icono. */
    fun initialOf(app: TvApp): String =
        app.name.trim().firstOrNull()?.uppercase() ?: "?"

    /**
     * Color derivado del identificador: siempre el mismo para la misma app, y con
     * saturacion y luminosidad fijas para que ninguno salga ilegible.
     */
    private fun fallbackColor(id: String): Color {
        val hue = ((id.hashCode().toLong() and 0xFFFFFFFFL) % 360L).toFloat()
        return Color.hsl(hue, saturation = 0.55f, lightness = 0.45f)
    }
}

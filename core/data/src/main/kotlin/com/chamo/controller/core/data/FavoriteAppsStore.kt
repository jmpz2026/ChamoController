package com.chamo.controller.core.data

import android.content.Context
import com.chamo.controller.protocol.api.TvApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Apps ancladas por el usuario.
 *
 * El protocolo de Android TV no permite listar lo que hay instalado, asi que el
 * lanzador se construye con una lista propuesta mas lo que el usuario anada a mano.
 * No hay nada secreto aqui, por eso va en claro y no por el Keystore.
 */
class FavoriteAppsStore(context: Context) {

    private val file = File(context.filesDir, "favorite_apps.tsv")

    suspend fun load(): List<TvApp> = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext DEFAULT_APPS

        file.readLines()
            .mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 2 || parts[0].isBlank()) null
                else TvApp(id = parts[0], name = parts[1])
            }
            .ifEmpty { DEFAULT_APPS }
    }

    suspend fun save(apps: List<TvApp>): Unit = withContext(Dispatchers.IO) {
        file.writeText(apps.joinToString("\n") { "${it.id}\t${it.name}" })
    }

    companion object {
        /**
         * Paquetes de las versiones para TV, que no son los mismos que en movil
         * (YouTube en Android TV es `.tv`, Netflix es `ninja`).
         */
        val DEFAULT_APPS: List<TvApp> = listOf(
            TvApp(id = "com.google.android.youtube.tv", name = "YouTube"),
            TvApp(id = "com.netflix.ninja", name = "Netflix"),
            TvApp(id = "com.amazon.amazonvideo.livingroom", name = "Prime Video"),
            TvApp(id = "com.disney.disneyplus", name = "Disney+"),
            TvApp(id = "com.spotify.tv.android", name = "Spotify"),
            TvApp(id = "com.plexapp.android", name = "Plex"),
            TvApp(id = "tv.twitch.android.app", name = "Twitch"),
        )
    }
}

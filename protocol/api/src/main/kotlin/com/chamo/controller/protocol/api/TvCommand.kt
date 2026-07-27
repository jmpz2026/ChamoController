package com.chamo.controller.protocol.api

import com.chamo.controller.core.model.TvKey

/** Orden que la UI manda a una TV, sin saber de que marca es. */
sealed interface TvCommand {

    /** Pulsacion de tecla. [longPress] usa START_LONG/END_LONG donde el protocolo lo permite. */
    data class Key(val key: TvKey, val longPress: Boolean = false) : TvCommand

    /** Volumen relativo: +1 sube un paso, -1 baja un paso. */
    data class Volume(val delta: Int) : TvCommand

    /** Volumen absoluto. Solo con Capability.VOLUME_ABSOLUTE. */
    data class SetVolume(val level: Int) : TvCommand

    data object MuteToggle : TvCommand

    /** [appId] es package name, id de canal (Roku) o deep link, segun la marca. */
    data class LaunchApp(val appId: String) : TvCommand

    /** Texto al campo de entrada activo de la TV. */
    data class Text(val text: String) : TvCommand

    /** Desplazamiento de puntero virtual, en pixeles logicos. */
    data class Pointer(val dx: Float, val dy: Float) : TvCommand

    /** Encendido por Wake-on-LAN: no viaja por la sesion, va como paquete magico UDP. */
    data object PowerOn : TvCommand

    data object PowerOff : TvCommand
}

/** App instalada en la TV, para el lanzador. */
data class TvApp(
    val id: String,
    val name: String,
    val iconUrl: String? = null,
)

package com.chamo.controller.core.model

/** Volumen reportado por la TV. Solo lo publican las marcas con [Capability.VOLUME_ABSOLUTE]. */
data class VolumeInfo(
    val level: Int,
    val max: Int,
    val muted: Boolean,
)

/**
 * Estado observable de la TV.
 *
 * Ojo: el protocolo de Android TV no expone estado de reproduccion (play/pause),
 * solo app en primer plano, volumen y encendido. No inventar campos que no llegan.
 */
data class TvState(
    val isOn: Boolean = false,
    val currentApp: String? = null,
    val volume: VolumeInfo? = null,
)

package com.chamo.controller.core.model

/**
 * Lo que un adapter sabe hacer de verdad.
 *
 * La UI se apaga sola: un boton cuya capacidad no esta declarada se muestra
 * deshabilitado en vez de fallar en silencio al pulsarlo.
 */
enum class Capability {
    /** Inyeccion de teclas del mando (D-pad, back, home, media). */
    KEYS,

    /** Subir/bajar volumen en pasos relativos. */
    VOLUME_RELATIVE,

    /** Fijar volumen absoluto y leer el nivel actual. */
    VOLUME_ABSOLUTE,

    /** Silenciar / quitar silencio. */
    MUTE,

    /** Lanzar apps por id de paquete o deep link. */
    APP_LAUNCH,

    /** Listar las apps instaladas en la TV. */
    APP_LIST,

    /** Enviar texto al campo de entrada activo de la TV. */
    TEXT_INPUT,

    /** Puntero / trackpad virtual. */
    POINTER,

    /** Apagar la TV por protocolo. */
    POWER_OFF,

    /** Encender por Wake-on-LAN (requiere MAC conocida). */
    POWER_ON_WOL,

    /** Reporta la app en primer plano. */
    CURRENT_APP,

    /** Entrada de voz. */
    VOICE,
}

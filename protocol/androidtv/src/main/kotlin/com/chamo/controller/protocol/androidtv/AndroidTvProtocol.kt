package com.chamo.controller.protocol.androidtv

/** Puerto de emparejamiento del Android TV Remote Service. */
const val ANDROID_TV_PAIRING_PORT: Int = 6467

/** Puerto de la sesion de control. */
const val ANDROID_TV_REMOTE_PORT: Int = 6466

/** Servicio mDNS que anuncian las TVs con el Android TV Remote Service. */
const val ANDROID_TV_MDNS_SERVICE: String = "_androidtvremote2._tcp"

/** Version de protocolo que espera la TV en cada PairingMessage. */
internal const val PAIRING_PROTOCOL_VERSION: Int = 2

/**
 * Constante magica que la TV espera en RemoteConfigure.code1 y en la respuesta a
 * RemoteSetActive. Sale de la ingenieria inversa de la app oficial; no tiene significado
 * documentado, pero la TV rechaza la sesion sin ella.
 */
internal const val REMOTE_MAGIC: Int = 622

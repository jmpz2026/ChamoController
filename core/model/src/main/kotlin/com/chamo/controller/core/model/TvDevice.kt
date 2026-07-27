package com.chamo.controller.core.model

/** Marca / familia de protocolo de una TV. Determina que adapter la controla. */
enum class Brand {
    ANDROID_TV,
    ROKU,
    SAMSUNG_TIZEN,
    LG_WEBOS,
    UNKNOWN,
}

/** Como se encontro el dispositivo. Util para diagnosticar redes que bloquean multicast. */
enum class DiscoverySource {
    MDNS,
    SSDP,
    PORT_PROBE,
    MANUAL,
    SAVED,
}

/**
 * Una TV localizada en la red.
 *
 * [id] es estable entre sesiones (MAC si se conoce, si no marca+modelo+ip).
 * [mac] es lo unico que permite encender la TV por Wake-on-LAN, por eso se guarda
 * siempre que se pueda extraer (TXT de mDNS, CN del certificado, o API de la marca).
 */
data class TvDevice(
    val id: String,
    val name: String,
    val brand: Brand,
    val host: String,
    val model: String? = null,
    val mac: String? = null,
    val discoveredVia: DiscoverySource = DiscoverySource.MANUAL,
) {
    val canWakeOnLan: Boolean get() = mac != null
}

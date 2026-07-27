package com.chamo.controller.core.discovery

import com.chamo.controller.core.model.Brand

/**
 * Deduce la marca a partir de las pistas que da cada mecanismo de descubrimiento.
 *
 * Devolver [Brand.UNKNOWN] es una respuesta legitima: el dispositivo aparecera en la
 * lista igualmente y el usuario podra intentar conectarlo, pero sin adivinar protocolo.
 */
object BrandInference {

    /** Puertos que delatan a cada marca cuando no hay ni mDNS ni SSDP. */
    val SIGNATURE_PORTS: Map<Int, Brand> = mapOf(
        6466 to Brand.ANDROID_TV,
        8060 to Brand.ROKU,
        8002 to Brand.SAMSUNG_TIZEN,
        8001 to Brand.SAMSUNG_TIZEN,
        3001 to Brand.LG_WEBOS,
        3000 to Brand.LG_WEBOS,
    )

    fun fromMdnsServiceType(serviceType: String): Brand = when {
        serviceType.contains("androidtvremote2", ignoreCase = true) -> Brand.ANDROID_TV
        serviceType.contains("googlecast", ignoreCase = true) -> Brand.ANDROID_TV
        else -> Brand.UNKNOWN
    }

    fun fromSsdp(response: SsdpResponse): Brand {
        val haystack = listOfNotNull(
            response.searchTarget,
            response.server,
            response.usn,
            response.location,
        ).joinToString(" ").lowercase()

        return when {
            haystack.contains("roku") -> Brand.ROKU
            haystack.contains("lge-com") || haystack.contains("webos") -> Brand.LG_WEBOS
            haystack.contains("samsung") -> Brand.SAMSUNG_TIZEN
            else -> Brand.UNKNOWN
        }
    }

    fun fromOpenPort(port: Int): Brand = SIGNATURE_PORTS[port] ?: Brand.UNKNOWN
}

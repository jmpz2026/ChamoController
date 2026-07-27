package com.chamo.controller.core.discovery

/**
 * Enumeracion de la subred local para el sondeo dirigido.
 *
 * Solo se enumeran redes razonablemente pequenas: barrer un /16 son 65.000 hosts y
 * ademas de inutil parece un escaneo hostil en la red del usuario.
 */
object Subnet {

    /** Prefijo minimo aceptado: /22 son 1.022 hosts. */
    const val MIN_PREFIX_LENGTH: Int = 22

    /**
     * Direcciones a sondear, excluyendo la de red, la de broadcast y la propia.
     * Devuelve lista vacia si la red es demasiado grande o el prefijo no tiene sentido.
     */
    fun hosts(ipv4: String, prefixLength: Int): List<String> {
        if (prefixLength !in MIN_PREFIX_LENGTH..30) return emptyList()
        val self = toInt(ipv4) ?: return emptyList()

        val mask = -1 shl (32 - prefixLength)
        val network = self and mask
        val broadcast = network or mask.inv()

        return ((network + 1) until broadcast)
            .filter { it != self }
            .map(::toIpv4)
    }

    fun toInt(ipv4: String): Int? {
        val parts = ipv4.split('.')
        if (parts.size != 4) return null
        var result = 0
        for (part in parts) {
            val octet = part.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            result = (result shl 8) or octet
        }
        return result
    }

    fun toIpv4(value: Int): String = buildString {
        append((value ushr 24) and 0xFF).append('.')
        append((value ushr 16) and 0xFF).append('.')
        append((value ushr 8) and 0xFF).append('.')
        append(value and 0xFF)
    }
}

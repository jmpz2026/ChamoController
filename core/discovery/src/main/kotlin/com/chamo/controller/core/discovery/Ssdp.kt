package com.chamo.controller.core.discovery

/** Respuesta a un M-SEARCH, ya troceada en cabeceras. */
data class SsdpResponse(val headers: Map<String, String>) {
    val location: String? get() = headers["location"]
    val searchTarget: String? get() = headers["st"]
    val server: String? get() = headers["server"]
    val usn: String? get() = headers["usn"]
}

/**
 * SSDP: descubrimiento por multicast UDP a 239.255.255.250:1900.
 *
 * Es el camino para Roku, LG y parte de Samsung. Muchos routers domesticos filtran
 * multicast entre clientes, por eso nunca es la unica fuente de descubrimiento.
 */
object Ssdp {

    const val MULTICAST_ADDRESS: String = "239.255.255.250"
    const val PORT: Int = 1900

    /** Roku expone su Externa Control Protocol bajo este ST. */
    const val ST_ROKU: String = "roku:ecp"

    /** Segunda pantalla de webOS. */
    const val ST_LG_WEBOS: String = "urn:lge-com:service:webos-second-screen:1"

    /** Red de arrastre para lo que no anuncie un ST propio. */
    const val ST_ALL: String = "ssdp:all"

    /**
     * [mx] son los segundos que el dispositivo puede esperar antes de responder;
     * escalona las respuestas para que no lleguen todas de golpe.
     */
    fun mSearch(searchTarget: String, mx: Int = 2): ByteArray = buildString {
        append("M-SEARCH * HTTP/1.1\r\n")
        append("HOST: $MULTICAST_ADDRESS:$PORT\r\n")
        append("MAN: \"ssdp:discover\"\r\n")
        append("MX: $mx\r\n")
        append("ST: $searchTarget\r\n")
        append("\r\n")
    }.toByteArray(Charsets.UTF_8)

    /**
     * Devuelve null si el texto no es una respuesta SSDP valida.
     * Las cabeceras se normalizan a minusculas porque cada fabricante las escribe distinto.
     */
    fun parseResponse(text: String): SsdpResponse? {
        val lines = text.split("\r\n", "\n").filter { it.isNotBlank() }
        val statusLine = lines.firstOrNull() ?: return null
        if (!statusLine.startsWith("HTTP/1.1 200", ignoreCase = true) &&
            !statusLine.startsWith("NOTIFY", ignoreCase = true)
        ) {
            return null
        }

        val headers = buildMap {
            for (line in lines.drop(1)) {
                val separator = line.indexOf(':')
                if (separator <= 0) continue
                val key = line.substring(0, separator).trim().lowercase()
                val value = line.substring(separator + 1).trim()
                if (key.isNotEmpty()) put(key, value)
            }
        }
        return if (headers.isEmpty()) null else SsdpResponse(headers)
    }

    /** Saca la IP de una cabecera LOCATION del tipo `http://192.168.1.50:8060/`. */
    fun hostFromLocation(location: String?): String? {
        val value = location ?: return null
        val withoutScheme = value.substringAfter("://", missingDelimiterValue = "")
        if (withoutScheme.isEmpty()) return null
        val authority = withoutScheme.substringBefore('/')
        val host = authority.substringBefore(':')
        return host.ifBlank { null }
    }
}

package com.chamo.controller.core.discovery

/**
 * Saca la MAC de donde se pueda. Sin MAC no hay Wake-on-LAN, y una TV apagada
 * no responde a nada por IP, asi que este dato vale mas de lo que parece.
 *
 * En Android TV la MAC viaja en el Common Name del certificado que presenta la TV,
 * con forma `atvremote/darcy/darcy/SHIELD Android TV/XX:XX:XX:XX:XX:XX`.
 */
object MacExtractor {

    private val MAC_PATTERN = Regex(
        "\\b([0-9A-Fa-f]{2}([:-])[0-9A-Fa-f]{2}(\\2[0-9A-Fa-f]{2}){4})\\b",
    )

    /** Busca una MAC en cualquier texto (CN de certificado, TXT de mDNS, JSON de la TV). */
    fun findIn(text: String?): String? {
        val value = text ?: return null
        return MAC_PATTERN.find(value)?.value?.lowercase()?.replace('-', ':')
    }

    /** El CN viene separado por barras; el ultimo trozo suele ser la MAC. */
    fun fromCertificateCommonName(commonName: String?): String? {
        val value = commonName ?: return null
        val candidate = value.substringAfterLast('/')
        return findIn(candidate) ?: findIn(value)
    }
}

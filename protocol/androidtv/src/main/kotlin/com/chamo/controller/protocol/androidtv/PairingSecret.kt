package com.chamo.controller.protocol.androidtv

import java.math.BigInteger
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey

/** El codigo que la TV muestra en pantalla: 6 caracteres hexadecimales. */
const val PAIRING_CODE_LENGTH: Int = 6

/** El codigo tecleado no cuadra con el que mostro la TV. */
class BadPairingCodeException(message: String) : IllegalArgumentException(message)

/**
 * Calculo del secreto de emparejamiento.
 *
 * SHA-256 sobre, en este orden exacto: modulo del certificado cliente, exponente del
 * cliente, modulo del servidor, exponente del servidor, y los 2 ultimos bytes del codigo.
 * Los primeros 2 caracteres del codigo (= primer byte) no se hashean: son un checksum
 * que debe coincidir con el primer byte del hash. Si no coincide, el usuario escribio mal
 * el codigo y no hace falta ni molestar a la TV.
 *
 * Todos los enteros van como big-endian sin byte de signo, por eso [unsignedBytes].
 */
internal object PairingSecret {

    fun compute(
        clientCertificate: X509Certificate,
        serverCertificate: X509Certificate,
        code: String,
    ): ByteArray {
        val codeBytes = parseCode(code)
        val client = clientCertificate.publicKey as? RSAPublicKey
            ?: error("El certificado cliente no es RSA")
        val server = serverCertificate.publicKey as? RSAPublicKey
            ?: error("El certificado de la TV no es RSA")

        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(unsignedBytes(client.modulus))
        digest.update(unsignedBytes(client.publicExponent))
        digest.update(unsignedBytes(server.modulus))
        digest.update(unsignedBytes(server.publicExponent))
        digest.update(codeBytes, 1, codeBytes.size - 1)
        val hash = digest.digest()

        if (hash[0] != codeBytes[0]) {
            throw BadPairingCodeException("El codigo no coincide con el mostrado en la TV")
        }
        return hash
    }

    /** Convierte los 6 caracteres hex en 3 bytes. */
    fun parseCode(code: String): ByteArray {
        val trimmed = code.trim()
        if (trimmed.length != PAIRING_CODE_LENGTH) {
            throw BadPairingCodeException(
                "El codigo debe tener $PAIRING_CODE_LENGTH caracteres, llegaron ${trimmed.length}",
            )
        }
        val bytes = ByteArray(PAIRING_CODE_LENGTH / 2)
        for (i in bytes.indices) {
            val high = Character.digit(trimmed[i * 2], 16)
            val low = Character.digit(trimmed[i * 2 + 1], 16)
            if (high < 0 || low < 0) {
                throw BadPairingCodeException("El codigo solo admite hexadecimal: $trimmed")
            }
            bytes[i] = ((high shl 4) or low).toByte()
        }
        return bytes
    }

    /** BigInteger.toByteArray anade un 0x00 delante si el bit alto esta puesto; el protocolo no lo espera. */
    fun unsignedBytes(value: BigInteger): ByteArray {
        val raw = value.toByteArray()
        return if (raw.size > 1 && raw[0] == 0.toByte()) raw.copyOfRange(1, raw.size) else raw
    }
}

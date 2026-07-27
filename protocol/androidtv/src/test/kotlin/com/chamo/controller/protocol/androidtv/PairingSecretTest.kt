package com.chamo.controller.protocol.androidtv

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigInteger

class PairingSecretTest {

    @Test
    fun `parseCode convierte 6 hex en 3 bytes`() {
        assertArrayEquals(
            byteArrayOf(0x01, 0xAB.toByte(), 0xCD.toByte()),
            PairingSecret.parseCode("01abcd"),
        )
    }

    @Test(expected = BadPairingCodeException::class)
    fun `parseCode rechaza longitud distinta de 6`() {
        PairingSecret.parseCode("12345")
    }

    @Test(expected = BadPairingCodeException::class)
    fun `parseCode rechaza caracteres no hexadecimales`() {
        PairingSecret.parseCode("12zz56")
    }

    @Test
    fun `unsignedBytes quita el byte de signo que anade BigInteger`() {
        // 0xFF tiene el bit alto puesto, asi que toByteArray() da [0x00, 0xFF].
        val value = BigInteger(1, byteArrayOf(0xFF.toByte()))

        assertArrayEquals(byteArrayOf(0xFF.toByte()), PairingSecret.unsignedBytes(value))
    }

    @Test
    fun `unsignedBytes no toca valores sin bit alto`() {
        val value = BigInteger.valueOf(0x7F)

        assertArrayEquals(byteArrayOf(0x7F), PairingSecret.unsignedBytes(value))
    }

    @Test
    fun `unsignedBytes conserva un cero interno`() {
        val value = BigInteger(1, byteArrayOf(0x01, 0x00, 0x01))

        assertArrayEquals(byteArrayOf(0x01, 0x00, 0x01), PairingSecret.unsignedBytes(value))
    }

    @Test
    fun `el exponente RSA habitual son tres bytes`() {
        // 65537 = 0x010001: es el caso que en las implementaciones JS obliga
        // a rellenar el hex a longitud par.
        assertArrayEquals(
            byteArrayOf(0x01, 0x00, 0x01),
            PairingSecret.unsignedBytes(BigInteger.valueOf(65537)),
        )
    }

    @Test
    fun `codigo con checksum equivocado se detecta sin hablar con la TV`() {
        val client = AndroidTvIdentity.generate("cliente")
        val server = AndroidTvIdentity.generate("tv")

        // Un codigo al azar casi nunca tiene el primer byte correcto; probamos
        // todos los primeros bytes menos el bueno y todos deben fallar.
        var rejected = 0
        for (candidate in 0..255) {
            val code = "%02x0000".format(candidate)
            runCatching {
                PairingSecret.compute(client.certificate, server.certificate, code)
            }.onFailure { if (it is BadPairingCodeException) rejected++ }
        }

        assertEquals("solo un primer byte puede ser valido", 255, rejected)
    }
}

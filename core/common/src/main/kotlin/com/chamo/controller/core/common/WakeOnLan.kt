package com.chamo.controller.core.common

import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Encendido por red.
 *
 * Una TV apagada no responde a nada por IP, asi que el unico camino es el paquete
 * magico: 6 bytes 0xFF seguidos de la MAC repetida 16 veces, en broadcast UDP.
 * Requiere que el usuario active WoWLAN / "encendido por red" en la TV.
 */
object WakeOnLan {

    /** Puerto habitual del paquete magico. Algunos equipos escuchan tambien en 7. */
    const val DEFAULT_PORT: Int = 9

    fun send(
        mac: String,
        broadcastAddress: String = "255.255.255.255",
        port: Int = DEFAULT_PORT,
    ) {
        val macBytes = parseMac(mac)
        val payload = ByteArray(6 + 16 * macBytes.size)
        payload.fill(0xFF.toByte(), 0, 6)
        for (repetition in 0 until 16) {
            System.arraycopy(macBytes, 0, payload, 6 + repetition * macBytes.size, macBytes.size)
        }

        DatagramSocket().use { socket ->
            socket.broadcast = true
            socket.send(
                DatagramPacket(
                    payload,
                    payload.size,
                    InetAddress.getByName(broadcastAddress),
                    port,
                ),
            )
        }
    }

    /** Acepta separadores `:` o `-`, o sin separador. */
    fun parseMac(mac: String): ByteArray {
        val cleaned = mac.replace(":", "").replace("-", "").trim()
        require(cleaned.length == 12) { "MAC invalida: $mac" }
        return ByteArray(6) { index ->
            val high = Character.digit(cleaned[index * 2], 16)
            val low = Character.digit(cleaned[index * 2 + 1], 16)
            require(high >= 0 && low >= 0) { "MAC invalida: $mac" }
            ((high shl 4) or low).toByte()
        }
    }
}

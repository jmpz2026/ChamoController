package com.chamo.controller.protocol.androidtv

import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Framing del protocolo Android TV Remote v2: cada mensaje viaja como
 * prefijo de longitud varint (el mismo `encodeDelimited` de protobuf) seguido del payload.
 *
 * Un chunk TCP puede traer varios mensajes o medio mensaje, asi que leer siempre
 * hasta completar la longitud anunciada.
 */
internal object ProtoFraming {

    /** Tope defensivo: ningun mensaje legitimo del protocolo se acerca a esto. */
    const val MAX_MESSAGE_BYTES: Int = 1 shl 20

    fun write(out: OutputStream, message: ByteArray) {
        writeVarint(out, message.size)
        out.write(message)
        out.flush()
    }

    /** Devuelve null si el flujo termino limpiamente entre mensajes. */
    fun read(input: InputStream): ByteArray? {
        val length = readVarint(input) ?: return null
        if (length < 0 || length > MAX_MESSAGE_BYTES) {
            throw IOException("Longitud de mensaje fuera de rango: $length")
        }
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read < 0) throw EOFException("Mensaje truncado: $offset de $length bytes")
            offset += read
        }
        return buffer
    }

    fun writeVarint(out: OutputStream, value: Int) {
        require(value >= 0) { "varint negativo: $value" }
        var remaining = value
        while (true) {
            if (remaining and 0x7F.inv() == 0) {
                out.write(remaining)
                return
            }
            out.write((remaining and 0x7F) or 0x80)
            remaining = remaining ushr 7
        }
    }

    /** Devuelve null en EOF limpio antes del primer byte. */
    fun readVarint(input: InputStream): Int? {
        var result = 0
        var shift = 0
        while (shift < 32) {
            val byte = input.read()
            if (byte < 0) {
                return if (shift == 0) null else throw EOFException("varint truncado")
            }
            result = result or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
        throw IOException("varint demasiado largo")
    }
}

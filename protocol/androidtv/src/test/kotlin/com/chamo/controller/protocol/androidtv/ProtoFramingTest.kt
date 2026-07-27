package com.chamo.controller.protocol.androidtv

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

class ProtoFramingTest {

    @Test
    fun `ida y vuelta de un mensaje`() {
        val payload = ByteArray(300) { it.toByte() }
        val out = ByteArrayOutputStream()

        ProtoFraming.write(out, payload)

        val read = ProtoFraming.read(ByteArrayInputStream(out.toByteArray()))
        assertArrayEquals(payload, read)
    }

    @Test
    fun `varias longitudes cruzando el limite del varint`() {
        for (size in listOf(0, 1, 127, 128, 129, 16_383, 16_384)) {
            val payload = ByteArray(size) { (it % 251).toByte() }
            val out = ByteArrayOutputStream()
            ProtoFraming.write(out, payload)

            val read = ProtoFraming.read(ByteArrayInputStream(out.toByteArray()))

            assertArrayEquals("fallo con tamano $size", payload, read)
        }
    }

    @Test
    fun `varios mensajes seguidos en el mismo buffer`() {
        val first = "uno".toByteArray()
        val second = "dos".toByteArray()
        val out = ByteArrayOutputStream()
        ProtoFraming.write(out, first)
        ProtoFraming.write(out, second)

        val input = ByteArrayInputStream(out.toByteArray())

        assertArrayEquals(first, ProtoFraming.read(input))
        assertArrayEquals(second, ProtoFraming.read(input))
        assertNull("tras el ultimo mensaje debe dar EOF limpio", ProtoFraming.read(input))
    }

    @Test
    fun `un mensaje partido en trozos se lee entero`() {
        val payload = ByteArray(500) { (it % 97).toByte() }
        val out = ByteArrayOutputStream()
        ProtoFraming.write(out, payload)

        // Simula lo que hace TCP de verdad: entregar el mensaje a cachos.
        val read = ProtoFraming.read(DripFeedStream(out.toByteArray(), chunkSize = 7))

        assertArrayEquals(payload, read)
    }

    @Test(expected = EOFException::class)
    fun `mensaje truncado revienta en vez de devolver basura`() {
        val out = ByteArrayOutputStream()
        ProtoFraming.write(out, ByteArray(100))
        val truncated = out.toByteArray().copyOfRange(0, 40)

        ProtoFraming.read(ByteArrayInputStream(truncated))
    }

    @Test(expected = IOException::class)
    fun `longitud absurda se rechaza sin reservar memoria`() {
        val out = ByteArrayOutputStream()
        ProtoFraming.writeVarint(out, ProtoFraming.MAX_MESSAGE_BYTES + 1)

        ProtoFraming.read(ByteArrayInputStream(out.toByteArray()))
    }

    @Test
    fun `varint de un byte para valores pequenos`() {
        val out = ByteArrayOutputStream()
        ProtoFraming.writeVarint(out, 127)

        assertEquals(1, out.size())
        assertEquals(127, ProtoFraming.readVarint(ByteArrayInputStream(out.toByteArray())))
    }

    /** Entrega los bytes de [chunkSize] en [chunkSize] para probar lecturas parciales. */
    private class DripFeedStream(
        private val data: ByteArray,
        private val chunkSize: Int,
    ) : InputStream() {
        private var position = 0

        override fun read(): Int =
            if (position >= data.size) -1 else data[position++].toInt() and 0xFF

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (position >= data.size) return -1
            val count = minOf(chunkSize, len, data.size - position)
            System.arraycopy(data, position, b, off, count)
            position += count
            return count
        }
    }
}

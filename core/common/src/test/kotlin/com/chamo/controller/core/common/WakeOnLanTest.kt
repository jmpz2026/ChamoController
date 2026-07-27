package com.chamo.controller.core.common

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WakeOnLanTest {

    @Test
    fun `acepta los tres formatos de MAC habituales`() {
        val expected = byteArrayOf(
            0x1A, 0x2B, 0x3C, 0x4D, 0x5E, 0x6F,
        )

        assertArrayEquals(expected, WakeOnLan.parseMac("1a:2b:3c:4d:5e:6f"))
        assertArrayEquals(expected, WakeOnLan.parseMac("1A-2B-3C-4D-5E-6F"))
        assertArrayEquals(expected, WakeOnLan.parseMac("1a2b3c4d5e6f"))
    }

    @Test
    fun `rechaza longitudes malas`() {
        assertThrows(IllegalArgumentException::class.java) {
            WakeOnLan.parseMac("1a:2b:3c")
        }
    }

    @Test
    fun `rechaza caracteres no hexadecimales`() {
        assertThrows(IllegalArgumentException::class.java) {
            WakeOnLan.parseMac("zz:2b:3c:4d:5e:6f")
        }
    }
}

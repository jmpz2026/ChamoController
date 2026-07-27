package com.chamo.controller.core.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MacExtractorTest {

    @Test
    fun `saca la MAC del Common Name de una Shield`() {
        val cn = "atvremote/darcy/darcy/SHIELD Android TV/AA:BB:CC:DD:EE:FF"

        assertEquals("aa:bb:cc:dd:ee:ff", MacExtractor.fromCertificateCommonName(cn))
    }

    @Test
    fun `acepta guiones y normaliza a dos puntos`() {
        assertEquals("aa:bb:cc:dd:ee:ff", MacExtractor.findIn("MAC=AA-BB-CC-DD-EE-FF"))
    }

    @Test
    fun `no confunde otras cadenas hexadecimales con una MAC`() {
        assertNull(MacExtractor.findIn("id=1a2b3c4d5e6f7a8b"))
        assertNull(MacExtractor.findIn("version 1.2.3"))
        assertNull(MacExtractor.findIn(null))
    }

    @Test
    fun `un CN sin MAC no inventa nada`() {
        assertNull(MacExtractor.fromCertificateCommonName("CN=ChamoController"))
    }
}

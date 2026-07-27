package com.chamo.controller.core.discovery

import com.chamo.controller.core.model.Brand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SsdpTest {

    @Test
    fun `el M-SEARCH lleva las cabeceras obligatorias`() {
        val text = String(Ssdp.mSearch(Ssdp.ST_ROKU))

        assertTrue(text.startsWith("M-SEARCH * HTTP/1.1\r\n"))
        assertTrue(text.contains("HOST: 239.255.255.250:1900\r\n"))
        assertTrue(text.contains("MAN: \"ssdp:discover\"\r\n"))
        assertTrue(text.contains("ST: roku:ecp\r\n"))
        assertTrue("debe terminar en linea en blanco", text.endsWith("\r\n\r\n"))
    }

    @Test
    fun `parsea una respuesta de Roku`() {
        val raw = """
            HTTP/1.1 200 OK
            Cache-Control: max-age=3600
            ST: roku:ecp
            USN: uuid:roku:ecp:1GU48T017973
            Location: http://192.168.1.44:8060/

        """.trimIndent().replace("\n", "\r\n")

        val response = Ssdp.parseResponse(raw)!!

        assertEquals("roku:ecp", response.searchTarget)
        assertEquals("http://192.168.1.44:8060/", response.location)
        assertEquals("192.168.1.44", Ssdp.hostFromLocation(response.location))
        assertEquals(Brand.ROKU, BrandInference.fromSsdp(response))
    }

    @Test
    fun `las cabeceras se normalizan sin importar como las escriba el fabricante`() {
        val raw = "HTTP/1.1 200 OK\r\nlOcAtIoN: http://10.0.0.5:1925/\r\nSERVER: WebOS/1.0\r\n\r\n"

        val response = Ssdp.parseResponse(raw)!!

        assertEquals("http://10.0.0.5:1925/", response.location)
        assertEquals("WebOS/1.0", response.server)
        assertEquals(Brand.LG_WEBOS, BrandInference.fromSsdp(response))
    }

    @Test
    fun `descarta lo que no es una respuesta SSDP`() {
        assertNull(Ssdp.parseResponse("hola que tal"))
        assertNull(Ssdp.parseResponse(""))
        assertNull(Ssdp.parseResponse("HTTP/1.1 404 Not Found\r\n\r\n"))
    }

    @Test
    fun `hostFromLocation aguanta entradas raras`() {
        assertEquals("192.168.1.9", Ssdp.hostFromLocation("http://192.168.1.9:8060/path"))
        assertEquals("192.168.1.9", Ssdp.hostFromLocation("https://192.168.1.9"))
        assertNull(Ssdp.hostFromLocation(null))
        assertNull(Ssdp.hostFromLocation("sin-esquema"))
    }

    @Test
    fun `marca desconocida cuando nada delata al fabricante`() {
        val response = SsdpResponse(mapOf("st" to "upnp:rootdevice"))

        assertEquals(Brand.UNKNOWN, BrandInference.fromSsdp(response))
    }
}

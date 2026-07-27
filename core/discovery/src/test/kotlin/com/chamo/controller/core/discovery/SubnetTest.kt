package com.chamo.controller.core.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubnetTest {

    @Test
    fun `un slash 24 da 253 candidatos`() {
        val hosts = Subnet.hosts("192.168.1.10", 24)

        // 254 utilizables menos la propia direccion.
        assertEquals(253, hosts.size)
        assertTrue(hosts.contains("192.168.1.1"))
        assertTrue(hosts.contains("192.168.1.254"))
        assertFalse("no debe sondearse a si mismo", hosts.contains("192.168.1.10"))
        assertFalse("ni la direccion de red", hosts.contains("192.168.1.0"))
        assertFalse("ni el broadcast", hosts.contains("192.168.1.255"))
    }

    @Test
    fun `no enumera redes enormes`() {
        assertTrue("un /16 son 65000 hosts", Subnet.hosts("10.0.0.5", 16).isEmpty())
        assertTrue(Subnet.hosts("10.0.0.5", 8).isEmpty())
    }

    @Test
    fun `acepta el limite de 22 bits`() {
        assertEquals(1021, Subnet.hosts("10.1.0.5", 22).size)
    }

    @Test
    fun `rechaza direcciones malformadas`() {
        assertTrue(Subnet.hosts("no.es.una.ip", 24).isEmpty())
        assertTrue(Subnet.hosts("192.168.1", 24).isEmpty())
        assertTrue(Subnet.hosts("192.168.1.300", 24).isEmpty())
    }

    @Test
    fun `conversion de ida y vuelta`() {
        val value = Subnet.toInt("192.168.1.44")!!

        assertEquals("192.168.1.44", Subnet.toIpv4(value))
    }
}

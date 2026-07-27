package com.chamo.controller.core.discovery

import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeviceMergerTest {

    @Test
    fun `el mismo equipo visto por tres fuentes queda como una sola entrada`() {
        val porProbe = device(
            name = "192.168.1.44",
            brand = Brand.UNKNOWN,
            source = DiscoverySource.PORT_PROBE,
        )
        val porSsdp = device(name = "Roku Ultra", brand = Brand.ROKU, source = DiscoverySource.SSDP)
        val porMdns = device(
            name = "Salon",
            brand = Brand.UNKNOWN,
            source = DiscoverySource.MDNS,
            mac = "aa:bb:cc:dd:ee:ff",
        )

        val result = DeviceMerger.mergeAll(listOf(porProbe, porSsdp, porMdns))

        assertEquals(1, result.size)
        val merged = result.single()
        assertEquals("la marca concreta gana a UNKNOWN", Brand.ROKU, merged.brand)
        assertEquals("mDNS manda sobre SSDP para el nombre", "Salon", merged.name)
        assertEquals("aa:bb:cc:dd:ee:ff", merged.mac)
        assertEquals(DiscoverySource.MDNS, merged.discoveredVia)
    }

    @Test
    fun `equipos en IPs distintas no se fusionan`() {
        val uno = device(host = "192.168.1.10")
        val dos = device(host = "192.168.1.11")

        assertEquals(2, DeviceMerger.mergeAll(listOf(uno, dos)).size)
    }

    @Test
    fun `una fuente peor no borra datos que ya teniamos`() {
        val bueno = device(
            name = "Salon",
            brand = Brand.ANDROID_TV,
            source = DiscoverySource.MDNS,
            mac = "aa:bb:cc:dd:ee:ff",
            model = "SHIELD",
        )
        val pobre = device(
            name = "192.168.1.44",
            brand = Brand.UNKNOWN,
            source = DiscoverySource.PORT_PROBE,
        )

        val merged = DeviceMerger.combine(bueno, pobre)

        assertEquals("Salon", merged.name)
        assertEquals(Brand.ANDROID_TV, merged.brand)
        assertEquals("SHIELD", merged.model)
        assertEquals("aa:bb:cc:dd:ee:ff", merged.mac)
    }

    @Test
    fun `el alta manual gana a todo lo descubierto`() {
        val descubierto = device(name = "Roku", source = DiscoverySource.MDNS)
        val manual = device(name = "TV del salon", source = DiscoverySource.MANUAL)

        val merged = DeviceMerger.combine(descubierto, manual)

        assertEquals("TV del salon", merged.name)
        assertEquals(DiscoverySource.MANUAL, merged.discoveredVia)
    }

    @Test
    fun `sin MAC en ninguna fuente sigue sin MAC`() {
        val merged = DeviceMerger.combine(device(), device(source = DiscoverySource.SSDP))

        assertNull(merged.mac)
    }

    private fun device(
        host: String = "192.168.1.44",
        name: String = "TV",
        brand: Brand = Brand.UNKNOWN,
        source: DiscoverySource = DiscoverySource.PORT_PROBE,
        mac: String? = null,
        model: String? = null,
    ) = TvDevice(
        id = host,
        name = name,
        brand = brand,
        host = host,
        model = model,
        mac = mac,
        discoveredVia = source,
    )
}

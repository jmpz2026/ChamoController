package com.chamo.controller.core.data

import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.protocol.api.TvCredentials
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class DeviceRecordCodecTest {

    @Test
    fun `ida y vuelta con certificado de cliente`() {
        val record = DeviceRecord(
            device = TvDevice(
                id = "aa:bb:cc:dd:ee:ff",
                name = "TV del salon",
                brand = Brand.ANDROID_TV,
                host = "192.168.1.44",
                model = "SHIELD Android TV",
                mac = "aa:bb:cc:dd:ee:ff",
                discoveredVia = DiscoverySource.MDNS,
            ),
            credentials = TvCredentials.ClientCertificate(
                pkcs12 = ByteArray(512) { (it % 256).toByte() },
                password = "secreto-largo".toCharArray(),
                serverCertificateSha256 = ByteArray(32) { it.toByte() },
            ),
        )

        val decoded = DeviceRecordCodec.decode(DeviceRecordCodec.encode(record))

        assertEquals(record.device, decoded.device)
        val credentials = decoded.credentials as TvCredentials.ClientCertificate
        assertArrayEquals(
            (record.credentials as TvCredentials.ClientCertificate).pkcs12,
            credentials.pkcs12,
        )
        assertEquals("secreto-largo", String(credentials.password))
        assertArrayEquals(ByteArray(32) { it.toByte() }, credentials.serverCertificateSha256)
    }

    @Test
    fun `ida y vuelta sin credencial`() {
        val record = DeviceRecord(
            device = TvDevice(
                id = "roku-1",
                name = "Roku",
                brand = Brand.ROKU,
                host = "192.168.1.9",
            ),
            credentials = null,
        )

        val decoded = DeviceRecordCodec.decode(DeviceRecordCodec.encode(record))

        assertEquals(record.device, decoded.device)
        assertNull(decoded.credentials)
    }

    @Test
    fun `campos opcionales nulos sobreviven`() {
        val record = DeviceRecord(
            device = TvDevice(
                id = "x",
                name = "TV",
                brand = Brand.UNKNOWN,
                host = "10.0.0.2",
                model = null,
                mac = null,
            ),
            credentials = TvCredentials.Token("token-samsung"),
        )

        val decoded = DeviceRecordCodec.decode(DeviceRecordCodec.encode(record))

        assertNull(decoded.device.model)
        assertNull(decoded.device.mac)
        assertEquals("token-samsung", (decoded.credentials as TvCredentials.Token).token)
    }

    @Test
    fun `sin huella del servidor se guarda como nulo, no como array vacio`() {
        val record = DeviceRecord(
            device = TvDevice(id = "x", name = "TV", brand = Brand.ANDROID_TV, host = "10.0.0.2"),
            credentials = TvCredentials.ClientCertificate(
                pkcs12 = byteArrayOf(1, 2, 3),
                password = "p".toCharArray(),
                serverCertificateSha256 = null,
            ),
        )

        val decoded = DeviceRecordCodec.decode(DeviceRecordCodec.encode(record))

        assertNull((decoded.credentials as TvCredentials.ClientCertificate).serverCertificateSha256)
    }

    @Test
    fun `los enums se guardan por nombre para aguantar reordenaciones`() {
        val record = DeviceRecord(
            device = TvDevice(
                id = "x",
                name = "TV",
                brand = Brand.LG_WEBOS,
                host = "10.0.0.2",
                discoveredVia = DiscoverySource.SSDP,
            ),
            credentials = TvCredentials.ClientKey("clave-lg"),
        )

        val encoded = DeviceRecordCodec.encode(record)

        assertEquals(true, String(encoded, Charsets.ISO_8859_1).contains("LG_WEBOS"))
        assertEquals(Brand.LG_WEBOS, DeviceRecordCodec.decode(encoded).device.brand)
    }

    @Test
    fun `datos corruptos fallan claro en vez de devolver basura`() {
        assertThrows(Exception::class.java) {
            DeviceRecordCodec.decode(byteArrayOf(9, 9, 9, 9, 9))
        }
    }

    @Test
    fun `una version futura se rechaza`() {
        val encoded = DeviceRecordCodec.encode(
            DeviceRecord(
                device = TvDevice(id = "x", name = "TV", brand = Brand.ROKU, host = "10.0.0.2"),
                credentials = null,
            ),
        )
        // Primer entero = version.
        encoded[3] = 99

        assertThrows(IOException::class.java) { DeviceRecordCodec.decode(encoded) }
    }
}

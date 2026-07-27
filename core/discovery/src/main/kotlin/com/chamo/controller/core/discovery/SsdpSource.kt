package com.chamo.controller.core.discovery

import android.content.Context
import android.net.wifi.WifiManager
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.SocketTimeoutException

/**
 * Descubrimiento por SSDP.
 *
 * Necesita un MulticastLock: sin el, el WiFi de Android descarta los paquetes multicast
 * que no van dirigidos al telefono y las respuestas simplemente no llegan.
 */
internal class SsdpSource(private val context: Context) {

    fun discover(
        searchTargets: List<String> = listOf(Ssdp.ST_ROKU, Ssdp.ST_LG_WEBOS, Ssdp.ST_ALL),
        listenMillis: Long = 4_000,
    ): Flow<TvDevice> = flow {
        val wifiManager = context.applicationContext
            .getSystemService(WifiManager::class.java)
        val lock = wifiManager?.createMulticastLock("chamo-ssdp")?.apply {
            setReferenceCounted(true)
            acquire()
        }

        try {
            DatagramSocket().use { socket ->
                socket.reuseAddress = true
                socket.broadcast = true
                socket.soTimeout = SOCKET_TIMEOUT_MILLIS

                val group = InetAddress.getByName(Ssdp.MULTICAST_ADDRESS)
                for (target in searchTargets) {
                    val payload = Ssdp.mSearch(target)
                    socket.send(DatagramPacket(payload, payload.size, group, Ssdp.PORT))
                }

                val buffer = ByteArray(BUFFER_BYTES)
                val deadline = System.currentTimeMillis() + listenMillis
                val seen = mutableSetOf<String>()

                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        socket.receive(packet)
                    } catch (_: SocketTimeoutException) {
                        continue
                    }

                    val text = String(packet.data, 0, packet.length, Charsets.UTF_8)
                    val response = Ssdp.parseResponse(text) ?: continue
                    val host = Ssdp.hostFromLocation(response.location)
                        ?: packet.address?.hostAddress
                        ?: continue

                    if (!seen.add(host)) continue
                    emit(toDevice(host, response))
                }
            }
        } finally {
            runCatching { lock?.release() }
        }
    }.flowOn(Dispatchers.IO)

    private fun toDevice(host: String, response: SsdpResponse): TvDevice {
        val brand = BrandInference.fromSsdp(response)
        return TvDevice(
            id = response.usn ?: host,
            name = response.server?.substringBefore(',')?.trim().orEmpty().ifBlank { host },
            brand = brand,
            host = host,
            model = response.server,
            mac = null,
            discoveredVia = DiscoverySource.SSDP,
        )
    }

    private companion object {
        const val SOCKET_TIMEOUT_MILLIS = 800
        const val BUFFER_BYTES = 2048
    }
}

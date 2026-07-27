package com.chamo.controller.core.discovery

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkAddress
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Ultimo recurso: llamar a la puerta de cada IP de la subred en los puertos que
 * delatan a cada marca.
 *
 * Hace falta porque hay routers domesticos con aislamiento de clientes o con el
 * multicast filtrado, donde ni mDNS ni SSDP devuelven nada pero la conexion directa
 * por IP si funciona.
 */
internal class PortProbeSource(private val context: Context) {

    fun discover(
        ports: Set<Int> = BrandInference.SIGNATURE_PORTS.keys,
        timeoutMillis: Int = 300,
        maxConcurrency: Int = 64,
    ): Flow<TvDevice> = callbackFlow {
        val local = localIpv4()
        if (local == null) {
            close()
            return@callbackFlow
        }

        val hosts = Subnet.hosts(local.address, local.prefixLength)
        val gate = Semaphore(maxConcurrency)

        for (host in hosts) {
            launch {
                gate.withPermit {
                    for (port in ports) {
                        if (!isOpen(host, port, timeoutMillis)) continue
                        trySend(
                            TvDevice(
                                id = host,
                                name = host,
                                brand = BrandInference.fromOpenPort(port),
                                host = host,
                                discoveredVia = DiscoverySource.PORT_PROBE,
                            ),
                        )
                        // Un solo puerto abierto basta para identificar el equipo.
                        break
                    }
                }
            }
        }

        awaitClose { }
    }.flowOn(Dispatchers.IO)

    private fun isOpen(host: String, port: Int, timeoutMillis: Int): Boolean = try {
        Socket().use { socket ->
            socket.connect(InetSocketAddress(host, port), timeoutMillis)
            true
        }
    } catch (_: Exception) {
        false
    }

    /** Direccion IPv4 del telefono en la red actual, con su prefijo. */
    private fun localIpv4(): LocalAddress? {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
            ?: return null
        val network = connectivity.activeNetwork ?: return null
        val properties = connectivity.getLinkProperties(network) ?: return null

        return properties.linkAddresses
            .firstOrNull { it.isIpv4() }
            ?.let { LocalAddress(it.address.hostAddress ?: return null, it.prefixLength) }
    }

    private fun LinkAddress.isIpv4(): Boolean = address.address.size == 4

    private data class LocalAddress(val address: String, val prefixLength: Int)
}

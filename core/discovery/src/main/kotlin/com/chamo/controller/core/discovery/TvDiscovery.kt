package com.chamo.controller.core.discovery

import android.content.Context
import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.scan

/**
 * Descubrimiento de TVs en la red local.
 *
 * Tres fuentes en paralelo porque ninguna funciona siempre: mDNS es la buena para
 * Android TV pero hay routers que filtran multicast, SSDP cubre Roku y LG, y el sondeo
 * de puertos es el que salva las redes con aislamiento de clientes.
 *
 * Si una fuente falla no se lleva por delante a las demas: cada una se aisla con catch.
 */
class TvDiscovery(private val context: Context) {

    private val mdns = MdnsSource(context)
    private val ssdp = SsdpSource(context)
    private val portProbe = PortProbeSource(context)

    /**
     * Lista acumulada, que va creciendo y afinandose segun llegan datos.
     *
     * [includePortProbe] a false para el refresco rapido; el sondeo tarda varios
     * segundos y solo merece la pena cuando las otras dos no encontraron nada.
     */
    fun discover(includePortProbe: Boolean = true): Flow<List<TvDevice>> = merge(
        mdns.discover(MdnsServices.ANDROID_TV_REMOTE).isolated(),
        mdns.discover(MdnsServices.GOOGLE_CAST).isolated(),
        ssdp.discover().isolated(),
        if (includePortProbe) portProbe.discover().isolated() else emptyFlow(),
    )
        .scan(emptyList<TvDevice>()) { accumulated, device ->
            DeviceMerger.merge(accumulated, device)
        }
        .distinctUntilChanged()

    /** Alta manual por IP, para cuando la red no deja descubrir nada. */
    fun manual(host: String, name: String = host, brand: Brand = Brand.UNKNOWN): TvDevice =
        TvDevice(
            id = host,
            name = name,
            brand = brand,
            host = host,
            discoveredVia = DiscoverySource.MANUAL,
        )

    /** Sin este permiso todo da timeout y parece que no hay TVs. */
    fun isLocalNetworkAllowed(): Boolean = LocalNetworkPermission.isGranted(context)

    private fun Flow<TvDevice>.isolated(): Flow<TvDevice> = catch { }
}

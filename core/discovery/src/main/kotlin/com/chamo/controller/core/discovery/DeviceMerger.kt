package com.chamo.controller.core.discovery

import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice

/**
 * Une lo que van soltando las tres fuentes.
 *
 * El mismo equipo aparece por mDNS, por SSDP y por sondeo de puertos, cada vez con
 * datos distintos: mDNS trae nombre bonito, SSDP trae marca, el sondeo solo trae IP.
 * Se fusiona por host quedandose siempre con el dato mas informativo.
 */
object DeviceMerger {

    /** Cuanto fiarse de cada fuente cuando dos discrepan. */
    private val sourceRank: Map<DiscoverySource, Int> = mapOf(
        DiscoverySource.MANUAL to 4,
        DiscoverySource.SAVED to 3,
        DiscoverySource.MDNS to 2,
        DiscoverySource.SSDP to 1,
        DiscoverySource.PORT_PROBE to 0,
    )

    fun merge(current: List<TvDevice>, incoming: TvDevice): List<TvDevice> {
        val index = current.indexOfFirst { it.host == incoming.host }
        if (index < 0) return current + incoming
        return current.toMutableList().apply { this[index] = combine(this[index], incoming) }
    }

    fun mergeAll(devices: List<TvDevice>): List<TvDevice> =
        devices.fold(emptyList()) { accumulated, device -> merge(accumulated, device) }

    fun combine(existing: TvDevice, incoming: TvDevice): TvDevice {
        val incomingWins =
            (sourceRank[incoming.discoveredVia] ?: 0) > (sourceRank[existing.discoveredVia] ?: 0)

        return existing.copy(
            // Una marca concreta siempre gana a UNKNOWN, venga de donde venga.
            brand = when {
                existing.brand != Brand.UNKNOWN -> existing.brand
                else -> incoming.brand
            },
            name = if (incomingWins || existing.name.isBlank()) {
                incoming.name.ifBlank { existing.name }
            } else {
                existing.name
            },
            model = existing.model ?: incoming.model,
            mac = existing.mac ?: incoming.mac,
            discoveredVia = if (incomingWins) incoming.discoveredVia else existing.discoveredVia,
            id = if (existing.id.isBlank()) incoming.id else existing.id,
        )
    }
}

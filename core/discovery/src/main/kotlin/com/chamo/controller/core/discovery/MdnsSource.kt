package com.chamo.controller.core.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.ext.SdkExtensions
import androidx.annotation.RequiresExtension
import com.chamo.controller.core.common.MacExtractor
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.InetAddress
import java.util.concurrent.Executors

/** Servicios mDNS que interesan. */
object MdnsServices {
    /** Android TV / Google TV con el Android TV Remote Service. */
    const val ANDROID_TV_REMOTE = "_androidtvremote2._tcp"

    /** Cast: no sirve para controlar, pero da nombre y modelo bonitos. */
    const val GOOGLE_CAST = "_googlecast._tcp"
}

/**
 * Descubrimiento por mDNS con [NsdManager].
 *
 * Ojo con el `resolveService` clasico: solo admite una resolucion a la vez y falla con
 * FAILURE_ALREADY_ACTIVE si se lanzan en paralelo. Por eso en API < 34 las resoluciones
 * van serializadas con un mutex, y en API >= 34 se usa la API nueva por callback.
 */
internal class MdnsSource(private val context: Context) {

    private val resolveMutex = Mutex()

    fun discover(serviceType: String): Flow<TvDevice> = callbackFlow {
        val nsdManager = context.getSystemService(NsdManager::class.java)
            ?: return@callbackFlow
        val executor = Executors.newSingleThreadExecutor()

        val listener = object : NsdManager.DiscoveryListener {
            override fun onServiceFound(service: NsdServiceInfo) {
                launch {
                    resolve(nsdManager, executor, service)?.let { trySend(it) }
                }
            }

            override fun onServiceLost(service: NsdServiceInfo) = Unit
            override fun onDiscoveryStarted(serviceType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                close(IllegalStateException("mDNS no arranco (codigo $errorCode)"))
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }

        nsdManager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)

        awaitClose {
            runCatching { nsdManager.stopServiceDiscovery(listener) }
            executor.shutdownNow()
        }
    }

    private suspend fun resolve(
        nsdManager: NsdManager,
        executor: java.util.concurrent.Executor,
        service: NsdServiceInfo,
    ): TvDevice? =
        if (supportsServiceInfoCallback()) {
            resolveModern(nsdManager, executor, service)
        } else {
            resolveMutex.withLock { resolveLegacy(nsdManager, service) }
        }

    /**
     * `registerServiceInfoCallback` no depende solo del nivel de API: llega con la
     * extension 7 del SDK de Tiramisu, que puede actualizarse aparte del sistema.
     */
    private fun supportsServiceInfoCallback(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            SdkExtensions.getExtensionVersion(Build.VERSION_CODES.TIRAMISU) >= TIRAMISU_EXTENSION

    @RequiresExtension(extension = Build.VERSION_CODES.TIRAMISU, version = TIRAMISU_EXTENSION)
    private suspend fun resolveModern(
        nsdManager: NsdManager,
        executor: java.util.concurrent.Executor,
        service: NsdServiceInfo,
    ): TvDevice? = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        val callback = object : NsdManager.ServiceInfoCallback {
            private var delivered = false

            override fun onServiceUpdated(serviceInfo: NsdServiceInfo) {
                if (delivered) return
                delivered = true
                runCatching { nsdManager.unregisterServiceInfoCallback(this) }
                continuation.resumeWith(Result.success(toDevice(serviceInfo)))
            }

            override fun onServiceLost() = finishWithNull()
            override fun onServiceInfoCallbackUnregistered() = Unit
            override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = finishWithNull()

            private fun finishWithNull() {
                if (delivered) return
                delivered = true
                continuation.resumeWith(Result.success(null))
            }
        }
        runCatching { nsdManager.registerServiceInfoCallback(service, executor, callback) }
            .onFailure { continuation.resumeWith(Result.success(null)) }

        continuation.invokeOnCancellation {
            runCatching { nsdManager.unregisterServiceInfoCallback(callback) }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolveLegacy(
        nsdManager: NsdManager,
        service: NsdServiceInfo,
    ): TvDevice? = kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
        nsdManager.resolveService(
            service,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    continuation.resumeWith(Result.success(null))
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    continuation.resumeWith(Result.success(toDevice(serviceInfo)))
                }
            },
        )
    }

    private fun toDevice(info: NsdServiceInfo): TvDevice? {
        val host = hostAddressOf(info) ?: return null
        val attributes = info.attributes.orEmpty()
        val friendlyName = attributes.textOf("fn") ?: info.serviceName
        val model = attributes.textOf("md")
        val mac = MacExtractor.findIn(attributes.textOf("bt"))

        return TvDevice(
            id = attributes.textOf("id") ?: host,
            name = friendlyName,
            brand = BrandInference.fromMdnsServiceType(info.serviceType.orEmpty()),
            host = host,
            model = model,
            mac = mac,
            discoveredVia = DiscoverySource.MDNS,
        )
    }

    @Suppress("DEPRECATION")
    private fun hostAddressOf(info: NsdServiceInfo): String? {
        val addresses: List<InetAddress> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                info.hostAddresses
            } else {
                listOfNotNull(info.host)
            }
        return addresses.firstOrNull { it.address.size == 4 }?.hostAddress
            ?: addresses.firstOrNull()?.hostAddress
    }

    private fun Map<String, ByteArray?>.textOf(key: String): String? =
        this[key]?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }

    private companion object {
        /** Version de la extension de Tiramisu que trae la API de ServiceInfoCallback. */
        const val TIRAMISU_EXTENSION = 7
    }
}

package com.chamo.controller.protocol.api

import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.core.model.TvState
import kotlinx.coroutines.flow.StateFlow

/**
 * Contrato unico de control de TV. La UI solo habla con esta interfaz.
 *
 * Anadir una marca nueva = un modulo nuevo que la implemente + una entrada en
 * [TvControllerFactory]. Nada de la UI cambia.
 */
interface TvController {

    /**
     * Se publica como flujo porque los datos del dispositivo se enriquecen durante la
     * sesion: la MAC, por ejemplo, no se conoce hasta ver el certificado de la TV.
     */
    val device: StateFlow<TvDevice>

    val state: StateFlow<ConnectionState>

    val tvState: StateFlow<TvState>

    /** Lo que esta marca soporta de verdad. La UI deshabilita el resto. */
    val capabilities: Set<Capability>

    /**
     * Abre la sesion usando las credenciales guardadas.
     * Si faltan o fueron revocadas, deja [state] en [ConnectionState.NeedsPairing].
     */
    suspend fun connect()

    /**
     * Arranca el emparejamiento. Devuelve null si la marca no lo necesita (Roku).
     * Para Android TV la TV muestra un codigo hex de 6 caracteres tras esta llamada.
     */
    suspend fun startPairing(): PairingSession?

    suspend fun send(command: TvCommand): Result<Unit>

    /** Lista de apps, solo con [Capability.APP_LIST]. */
    suspend fun listApps(): Result<List<TvApp>>

    fun disconnect()
}

/** Emparejamiento en curso. Se cierra al completarse o al cancelar. */
interface PairingSession {

    /** true si el usuario debe teclear un codigo mostrado en la TV. */
    val requiresCode: Boolean

    /**
     * Entrega el codigo mostrado en la TV y termina el emparejamiento.
     * Devuelve las credenciales a persistir (certificado, token o client-key).
     */
    suspend fun submitCode(code: String): Result<TvCredentials>

    /** Para marcas sin codigo: espera a que el usuario acepte el aviso en la TV. */
    suspend fun awaitApproval(): Result<TvCredentials>

    fun cancel()
}

/**
 * Credencial persistente por dispositivo.
 * Se guarda cifrada con una clave del Android Keystore.
 */
sealed interface TvCredentials {

    /**
     * Android TV: PKCS#12 con el par de claves y el certificado de cliente.
     *
     * [serverCertificateSha256] es la huella del certificado que presento la TV al
     * emparejar. Se guarda para fijarla (pin) en conexiones futuras: si en esa IP
     * aparece otro certificado, no es la misma TV.
     */
    data class ClientCertificate(
        val pkcs12: ByteArray,
        val password: CharArray,
        val serverCertificateSha256: ByteArray? = null,
    ) : TvCredentials {
        override fun equals(other: Any?): Boolean =
            this === other || (other is ClientCertificate && pkcs12.contentEquals(other.pkcs12))

        override fun hashCode(): Int = pkcs12.contentHashCode()
    }

    /** Samsung Tizen. */
    data class Token(val token: String) : TvCredentials

    /** LG webOS. */
    data class ClientKey(val clientKey: String) : TvCredentials

    /** Roku y similares: no hay autenticacion. */
    data object None : TvCredentials
}

/** Resuelve el adapter correcto para un dispositivo segun su marca. */
interface TvControllerFactory {
    fun create(device: TvDevice, credentials: TvCredentials?): TvController
}

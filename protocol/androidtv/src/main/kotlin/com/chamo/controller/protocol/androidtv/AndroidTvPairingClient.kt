package com.chamo.controller.protocol.androidtv

import com.chamo.controller.protocol.androidtv.proto.pairing.PairingConfiguration
import com.chamo.controller.protocol.androidtv.proto.pairing.PairingEncoding
import com.chamo.controller.protocol.androidtv.proto.pairing.PairingMessage
import com.chamo.controller.protocol.androidtv.proto.pairing.PairingRequest
import com.chamo.controller.protocol.androidtv.proto.pairing.PairingSecret as PairingSecretMessage
import com.chamo.controller.protocol.androidtv.proto.pairing.RoleType
import com.google.protobuf.ByteString
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLSocket

/** La TV rechazo el emparejamiento por algo distinto a un codigo mal tecleado. */
class PairingFailedException(message: String) : IOException(message)

/** Resultado de un emparejamiento correcto: lo que hay que persistir. */
data class PairingOutcome(
    val identity: AndroidTvIdentity,
    val serverCertificateSha256: ByteArray,
) {
    override fun equals(other: Any?): Boolean =
        this === other ||
            (other is PairingOutcome && serverCertificateSha256.contentEquals(other.serverCertificateSha256))

    override fun hashCode(): Int = serverCertificateSha256.contentHashCode()
}

/**
 * Emparejamiento contra el puerto 6467.
 *
 * Secuencia: PairingRequest -> Ack -> PairingOption -> Option -> PairingConfiguration ->
 * ConfigurationAck (aqui la TV muestra el codigo) -> PairingSecret -> SecretAck.
 *
 * La instancia es de un solo uso: [close] al terminar o al cancelar.
 */
internal class AndroidTvPairingClient(
    private val host: String,
    private val identity: AndroidTvIdentity,
    private val clientName: String,
    private val serviceName: String,
    private val port: Int = ANDROID_TV_PAIRING_PORT,
    private val connectTimeoutMillis: Int = 10_000,
    private val readTimeoutMillis: Int = 30_000,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {

    private var socket: SSLSocket? = null
    private var serverCertificate: X509Certificate? = null

    /**
     * Conecta y avanza hasta que la TV muestra el codigo en pantalla.
     * Al volver de esta llamada el usuario ya puede leer los 6 caracteres.
     */
    suspend fun start(): Unit = withContext(dispatcher) {
        // Sin pin: durante el emparejamiento es la primera vez que vemos este certificado.
        val ssl = AndroidTvTls.connect(
            host = host,
            port = port,
            identity = identity,
            pinnedServerSha256 = null,
            connectTimeoutMillis = connectTimeoutMillis,
            readTimeoutMillis = readTimeoutMillis,
        )
        socket = ssl
        serverCertificate = AndroidTvTls.serverCertificate(ssl)

        send(
            builder()
                .setPairingRequest(
                    PairingRequest.newBuilder()
                        .setServiceName(serviceName)
                        .setClientName(clientName),
                )
                .build(),
        )
        expect("PairingRequestAck") { it.hasPairingRequestAck() }

        send(
            builder()
                .setPairingOption(
                    com.chamo.controller.protocol.androidtv.proto.pairing.PairingOption.newBuilder()
                        .addInputEncodings(hexEncoding())
                        .setPreferredRole(RoleType.ROLE_TYPE_INPUT),
                )
                .build(),
        )
        expect("PairingOption") { it.hasPairingOption() }

        send(
            builder()
                .setPairingConfiguration(
                    PairingConfiguration.newBuilder()
                        .setEncoding(hexEncoding())
                        .setClientRole(RoleType.ROLE_TYPE_INPUT),
                )
                .build(),
        )
        expect("PairingConfigurationAck") { it.hasPairingConfigurationAck() }
    }

    /**
     * Entrega el codigo mostrado en la TV.
     *
     * Lanza [BadPairingCodeException] si el checksum local ya delata un error de tecleo,
     * o si la TV responde STATUS_BAD_SECRET.
     */
    suspend fun submitCode(code: String): PairingOutcome = withContext(dispatcher) {
        val server = serverCertificate ?: error("submitCode() sin start() previo")
        val secret = PairingSecret.compute(identity.certificate, server, code)

        send(
            builder()
                .setPairingSecret(
                    PairingSecretMessage.newBuilder().setSecret(ByteString.copyFrom(secret)),
                )
                .build(),
        )
        expect("PairingSecretAck") { it.hasPairingSecretAck() }

        PairingOutcome(
            identity = identity,
            serverCertificateSha256 = AndroidTvTls.fingerprint(server),
        )
    }

    override fun close() {
        runCatching { socket?.close() }
        socket = null
    }

    private fun builder(): PairingMessage.Builder = PairingMessage.newBuilder()
        .setProtocolVersion(PAIRING_PROTOCOL_VERSION)
        .setStatus(PairingMessage.Status.STATUS_OK)

    private fun hexEncoding(): PairingEncoding.Builder = PairingEncoding.newBuilder()
        .setType(PairingEncoding.EncodingType.ENCODING_TYPE_HEXADECIMAL)
        .setSymbolLength(PAIRING_CODE_LENGTH)

    private fun send(message: PairingMessage) {
        val out = socket?.outputStream ?: throw IOException("Conexion de emparejamiento cerrada")
        ProtoFraming.write(out, message.toByteArray())
    }

    private fun expect(what: String, predicate: (PairingMessage) -> Boolean): PairingMessage {
        val input = socket?.inputStream ?: throw IOException("Conexion de emparejamiento cerrada")
        val raw = ProtoFraming.read(input)
            ?: throw PairingFailedException("La TV corto la conexion esperando $what")
        val message = PairingMessage.parseFrom(raw)

        when (message.status) {
            PairingMessage.Status.STATUS_OK -> Unit
            PairingMessage.Status.STATUS_BAD_SECRET ->
                throw BadPairingCodeException("La TV rechazo el codigo")
            PairingMessage.Status.STATUS_BAD_CONFIGURATION ->
                throw PairingFailedException("La TV rechazo la configuracion de emparejamiento")
            else ->
                throw PairingFailedException("La TV respondio ${message.status} esperando $what")
        }

        if (!predicate(message)) {
            throw PairingFailedException("Se esperaba $what y llego otro mensaje")
        }
        return message
    }
}

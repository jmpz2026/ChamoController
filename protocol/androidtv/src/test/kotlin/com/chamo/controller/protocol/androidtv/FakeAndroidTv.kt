package com.chamo.controller.protocol.androidtv

import com.chamo.controller.protocol.androidtv.proto.pairing.PairingMessage
import com.chamo.controller.protocol.androidtv.proto.pairing.PairingRequestAck
import com.chamo.controller.protocol.androidtv.proto.pairing.PairingSecretAck
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteConfigure
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteDeviceInfo
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyInject
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteMessage
import com.chamo.controller.protocol.androidtv.proto.remote.RemotePingRequest
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteSetActive
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteStart
import com.google.protobuf.ByteString
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.security.interfaces.RSAPublicKey
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLServerSocket
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * TV de mentira que habla el protocolo real por los dos puertos.
 *
 * Existe para poder iterar el protocolo sin una TV delante: cubre el emparejamiento
 * completo (incluido el codigo que "muestra en pantalla"), el handshake de la sesion,
 * el ping/pong y la recepcion de teclas.
 */
internal class FakeAndroidTv(
    private val serverName: String = "FakeTv",
) : AutoCloseable {

    private val identity = AndroidTvIdentity.generate(serverName)
    private val random = SecureRandom()

    private val pairingServer: SSLServerSocket = newServerSocket()
    private val remoteServer: SSLServerSocket = newServerSocket()

    val pairingPort: Int get() = pairingServer.localPort
    val remotePort: Int get() = remoteServer.localPort

    /** Lo que la TV estaria mostrando en pantalla. Null hasta llegar a ese paso. */
    @Volatile
    var displayedCode: String? = null
        private set

    /** Se libera cuando el codigo ya esta "en pantalla". */
    val codeDisplayed = CountDownLatch(1)

    /** Teclas que ha recibido, en orden. */
    val receivedKeys = LinkedBlockingQueue<RemoteKeyInject>()

    /** Se libera cuando el cliente completa el handshake de la sesion. */
    val sessionReady = CountDownLatch(1)

    /** Cuantas sesiones de control ha aceptado; sirve para ver que hubo reconexion. */
    val sessionCount = java.util.concurrent.atomic.AtomicInteger(0)

    @Volatile
    private var remoteSocket: SSLSocket? = null

    /** Respuestas a ping recibidas del cliente. */
    val pongs = LinkedBlockingQueue<Int>()

    @Volatile
    private var rejectSecret = false

    @Volatile
    private var closed = false

    private val threads = mutableListOf<Thread>()

    fun start() {
        threads += daemon("fake-tv-pairing") { runPairing() }
        threads += daemon("fake-tv-remote") { runRemote() }
    }

    /** Fuerza que la TV conteste STATUS_BAD_SECRET aunque el hash sea correcto. */
    fun rejectNextSecret() {
        rejectSecret = true
    }

    fun awaitCode(timeoutSeconds: Long = 10): String {
        check(codeDisplayed.await(timeoutSeconds, TimeUnit.SECONDS)) {
            "La TV falsa nunca mostro el codigo"
        }
        return requireNonNullCode()
    }

    override fun close() {
        closed = true
        runCatching { pairingServer.close() }
        runCatching { remoteServer.close() }
        threads.forEach { it.interrupt() }
    }

    // --- Emparejamiento (puerto 6467 en una TV real) ---

    private fun runPairing() {
        val socket = pairingServer.accept() as SSLSocket
        socket.use {
            it.startHandshake()
            val clientCertificate = it.session.peerCertificates.first() as X509Certificate
            val input = it.inputStream
            val output = it.outputStream

            expect(input) { m -> m.hasPairingRequest() }
            write(
                output,
                ok().setPairingRequestAck(PairingRequestAck.newBuilder().setServerName(serverName))
                    .build(),
            )

            val option = expect(input) { m -> m.hasPairingOption() }
            write(output, ok().setPairingOption(option.pairingOption).build())

            expect(input) { m -> m.hasPairingConfiguration() }
            write(
                output,
                ok().setPairingConfigurationAck(
                    com.chamo.controller.protocol.androidtv.proto.pairing
                        .PairingConfigurationAck.newBuilder(),
                ).build(),
            )

            // Aqui la TV real enciende el codigo en pantalla.
            val expectedSecret = generateCode(clientCertificate)
            codeDisplayed.countDown()

            val secretMessage = expect(input) { m -> m.hasPairingSecret() }
            val received = secretMessage.pairingSecret.secret.toByteArray()

            if (rejectSecret || !MessageDigest.isEqual(expectedSecret, received)) {
                write(
                    output,
                    PairingMessage.newBuilder()
                        .setProtocolVersion(PAIRING_PROTOCOL_VERSION)
                        .setStatus(PairingMessage.Status.STATUS_BAD_SECRET)
                        .build(),
                )
            } else {
                write(
                    output,
                    ok().setPairingSecretAck(
                        PairingSecretAck.newBuilder().setSecret(ByteString.copyFrom(received)),
                    ).build(),
                )
            }
        }
    }

    /**
     * Reproduce como una TV real fabrica el codigo: elige 2 bytes al azar, calcula el
     * hash con los dos certificados, y muestra hash[0] + esos 2 bytes en hexadecimal.
     */
    private fun generateCode(clientCertificate: X509Certificate): ByteArray {
        val nonce = ByteArray(2).also(random::nextBytes)
        val client = clientCertificate.publicKey as RSAPublicKey
        val server = identity.certificate.publicKey as RSAPublicKey

        val digest = MessageDigest.getInstance("SHA-256").apply {
            update(PairingSecret.unsignedBytes(client.modulus))
            update(PairingSecret.unsignedBytes(client.publicExponent))
            update(PairingSecret.unsignedBytes(server.modulus))
            update(PairingSecret.unsignedBytes(server.publicExponent))
            update(nonce)
        }.digest()

        displayedCode = "%02x%02x%02x".format(digest[0], nonce[0], nonce[1])
        return digest
    }

    private fun requireNonNullCode(): String =
        displayedCode ?: error("La TV falsa no tiene codigo")

    // --- Sesion de control (puerto 6466 en una TV real) ---

    /** Corta la sesion de control como haria una TV al dormirse. */
    fun dropConnection() {
        runCatching { remoteSocket?.close() }
    }

    /** Acepta conexiones en bucle: sin esto no se puede probar la reconexion. */
    private fun runRemote() {
        while (!closed) {
            val socket = runCatching { remoteServer.accept() as SSLSocket }.getOrNull() ?: return
            remoteSocket = socket
            sessionCount.incrementAndGet()
            runCatching { serveRemote(socket) }
            runCatching { socket.close() }
        }
    }

    private fun serveRemote(socket: SSLSocket) {
        socket.use {
            it.startHandshake()
            val input = it.inputStream
            val output = it.outputStream

            // La TV es quien abre el handshake, no el cliente.
            writeRemote(
                output,
                RemoteMessage.newBuilder()
                    .setRemoteConfigure(
                        RemoteConfigure.newBuilder()
                            .setCode1(REMOTE_MAGIC)
                            .setDeviceInfo(
                                RemoteDeviceInfo.newBuilder()
                                    .setModel("FakeTv")
                                    .setVendor("Chamo")
                                    .setPackageName("com.fake.tv")
                                    .setAppVersion("1.0"),
                            ),
                    )
                    .build(),
            )
            readRemote(input) // RemoteConfigure del cliente

            writeRemote(
                output,
                RemoteMessage.newBuilder()
                    .setRemoteSetActive(RemoteSetActive.newBuilder().setActive(REMOTE_MAGIC))
                    .build(),
            )
            readRemote(input) // RemoteSetActive del cliente
            sessionReady.countDown()

            writeRemote(
                output,
                RemoteMessage.newBuilder()
                    .setRemoteStart(RemoteStart.newBuilder().setStarted(true))
                    .build(),
            )
            writeRemote(
                output,
                RemoteMessage.newBuilder()
                    .setRemotePingRequest(RemotePingRequest.newBuilder().setVal1(42))
                    .build(),
            )

            while (!closed) {
                val message = readRemote(input) ?: break
                when {
                    message.hasRemoteKeyInject() -> receivedKeys.add(message.remoteKeyInject)
                    message.hasRemotePingResponse() -> pongs.add(message.remotePingResponse.val1)
                }
            }
        }
    }

    // --- Utilidades ---

    private fun ok(): PairingMessage.Builder = PairingMessage.newBuilder()
        .setProtocolVersion(PAIRING_PROTOCOL_VERSION)
        .setStatus(PairingMessage.Status.STATUS_OK)

    private fun write(out: java.io.OutputStream, message: PairingMessage) =
        ProtoFraming.write(out, message.toByteArray())

    private fun writeRemote(out: java.io.OutputStream, message: RemoteMessage) =
        ProtoFraming.write(out, message.toByteArray())

    private fun readRemote(input: java.io.InputStream): RemoteMessage? =
        ProtoFraming.read(input)?.let(RemoteMessage::parseFrom)

    private fun expect(
        input: java.io.InputStream,
        predicate: (PairingMessage) -> Boolean,
    ): PairingMessage {
        val raw = ProtoFraming.read(input) ?: error("El cliente cerro la conexion")
        val message = PairingMessage.parseFrom(raw)
        check(predicate(message)) { "Mensaje inesperado del cliente: $message" }
        return message
    }

    private fun newServerSocket(): SSLServerSocket {
        val keyManagerFactory =
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(identity.keyStore, AndroidTvIdentity.passwordOf(identity))
            }
        val context = SSLContext.getInstance("TLS").apply {
            init(keyManagerFactory.keyManagers, arrayOf(AcceptAllClients), SecureRandom())
        }
        return (context.serverSocketFactory.createServerSocket(0) as SSLServerSocket).apply {
            // Imprescindible: sin esto no llega el certificado del cliente y no hay secreto.
            needClientAuth = true
        }
    }

    private fun daemon(name: String, block: () -> Unit): Thread =
        Thread({ runCatching(block) }, name).apply {
            isDaemon = true
            start()
        }

    private object AcceptAllClients : X509TrustManager {
        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}

package com.chamo.controller.protocol.androidtv

import com.chamo.controller.core.model.VolumeInfo
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteAppLinkLaunchRequest
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteConfigure
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteDeviceInfo
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteDirection
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyCode
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyInject
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteMessage
import com.chamo.controller.protocol.androidtv.proto.remote.RemotePingResponse
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteSetActive
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.net.ssl.SSLSocket

/** Novedades que la TV empuja durante la sesion. */
internal sealed interface SessionEvent {
    /** Handshake completo: la TV acepta comandos. */
    data object Ready : SessionEvent

    data class Powered(val isOn: Boolean) : SessionEvent

    data class Volume(val info: VolumeInfo) : SessionEvent

    data class CurrentApp(val packageName: String) : SessionEvent

    data class Failed(val message: String) : SessionEvent

    data class Closed(val cause: Throwable?) : SessionEvent
}

/**
 * Sesion de control contra el puerto 6466.
 *
 * Ojo con la direccion del handshake: aqui el cliente es reactivo. La TV manda
 * RemoteConfigure y RemoteSetActive, y nosotros contestamos; no al reves. Y los
 * RemotePingRequest hay que responderlos siempre o la TV cierra la conexion.
 */
internal class AndroidTvRemoteSession(
    private val host: String,
    private val identity: AndroidTvIdentity,
    private val pinnedServerSha256: ByteArray?,
    private val deviceInfo: RemoteDeviceInfo,
    private val port: Int = ANDROID_TV_REMOTE_PORT,
    private val connectTimeoutMillis: Int = 10_000,
    /** Si la TV no dice nada en este tiempo (ni siquiera un ping), damos la sesion por muerta. */
    private val idleTimeoutMillis: Int = 60_000,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : AutoCloseable {

    private val _events = MutableSharedFlow<SessionEvent>(replay = 0, extraBufferCapacity = 64)
    val events: SharedFlow<SessionEvent> = _events.asSharedFlow()

    /**
     * Los eventos no tienen replay, asi que quien conecte debe suscribirse antes de
     * arrancar [run] o se pierde el "Ready". Esto permite esperar a que haya suscriptor.
     */
    val subscriberCount: StateFlow<Int> get() = _events.subscriptionCount

    /** Un unico cerrojo para todas las escrituras al socket. */
    private val writeLock = Any()

    @Volatile
    private var socket: SSLSocket? = null

    @Volatile
    private var closed = false

    suspend fun open() = withContext(dispatcher) {
        socket = AndroidTvTls.connect(
            host = host,
            port = port,
            identity = identity,
            pinnedServerSha256 = pinnedServerSha256,
            connectTimeoutMillis = connectTimeoutMillis,
            readTimeoutMillis = idleTimeoutMillis,
        )
    }

    /** Bucle de lectura. Vuelve cuando la sesion se cierra o falla. */
    suspend fun run() = withContext(dispatcher) {
        val input = socket?.inputStream ?: throw IOException("run() sin open() previo")
        var cause: Throwable? = null
        try {
            while (!closed) {
                val raw = ProtoFraming.read(input) ?: break
                handle(RemoteMessage.parseFrom(raw))
            }
        } catch (e: Throwable) {
            if (!closed) cause = e
        } finally {
            _events.tryEmit(SessionEvent.Closed(cause))
        }
    }

    suspend fun sendKey(key: RemoteKeyCode, longPress: Boolean) {
        if (longPress) {
            send(keyMessage(key, RemoteDirection.START_LONG))
            send(keyMessage(key, RemoteDirection.END_LONG))
        } else {
            send(keyMessage(key, RemoteDirection.SHORT))
        }
    }

    suspend fun launchApp(appLink: String) = send(
        RemoteMessage.newBuilder()
            .setRemoteAppLinkLaunchRequest(
                RemoteAppLinkLaunchRequest.newBuilder().setAppLink(appLink),
            )
            .build(),
    )

    override fun close() {
        closed = true
        runCatching { socket?.close() }
        socket = null
    }

    private fun keyMessage(key: RemoteKeyCode, direction: RemoteDirection): RemoteMessage =
        RemoteMessage.newBuilder()
            .setRemoteKeyInject(
                RemoteKeyInject.newBuilder().setKeyCode(key).setDirection(direction),
            )
            .build()

    private suspend fun send(message: RemoteMessage) = withContext(dispatcher) {
        val out = socket?.outputStream ?: throw IOException("Sesion cerrada")
        writeMessage(out, message)
    }

    /**
     * Version no suspendida: el bucle de lectura contesta pings y handshake desde su
     * propio hilo. Comparte cerrojo con [send] para no entrelazar dos mensajes en el socket.
     */
    private fun sendBlocking(message: RemoteMessage) {
        val out = socket?.outputStream ?: return
        writeMessage(out, message)
    }

    private fun writeMessage(out: java.io.OutputStream, message: RemoteMessage) {
        synchronized(writeLock) { ProtoFraming.write(out, message.toByteArray()) }
    }

    private fun handle(message: RemoteMessage) {
        when {
            message.hasRemoteConfigure() -> {
                sendBlocking(
                    RemoteMessage.newBuilder()
                        .setRemoteConfigure(
                            RemoteConfigure.newBuilder()
                                .setCode1(REMOTE_MAGIC)
                                .setDeviceInfo(deviceInfo),
                        )
                        .build(),
                )
                _events.tryEmit(SessionEvent.Ready)
            }

            message.hasRemoteSetActive() -> sendBlocking(
                RemoteMessage.newBuilder()
                    .setRemoteSetActive(RemoteSetActive.newBuilder().setActive(REMOTE_MAGIC))
                    .build(),
            )

            message.hasRemotePingRequest() -> sendBlocking(
                RemoteMessage.newBuilder()
                    .setRemotePingResponse(
                        RemotePingResponse.newBuilder().setVal1(message.remotePingRequest.val1),
                    )
                    .build(),
            )

            message.hasRemoteStart() ->
                _events.tryEmit(SessionEvent.Powered(message.remoteStart.started))

            message.hasRemoteSetVolumeLevel() -> {
                val volume = message.remoteSetVolumeLevel
                _events.tryEmit(
                    SessionEvent.Volume(
                        VolumeInfo(
                            level = volume.volumeLevel,
                            max = volume.volumeMax,
                            muted = volume.volumeMuted,
                        ),
                    ),
                )
            }

            message.hasRemoteImeKeyInject() ->
                _events.tryEmit(
                    SessionEvent.CurrentApp(message.remoteImeKeyInject.appInfo.appPackage),
                )

            // RemoteError.message no es texto: es el RemoteMessage que la TV rechazo.
            message.hasRemoteError() ->
                _events.tryEmit(
                    SessionEvent.Failed(
                        "La TV rechazo un mensaje (value=${message.remoteError.value})",
                    ),
                )
        }
    }
}

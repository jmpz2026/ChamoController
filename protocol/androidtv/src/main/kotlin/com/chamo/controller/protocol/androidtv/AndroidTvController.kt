package com.chamo.controller.protocol.androidtv

import com.chamo.controller.core.common.WakeOnLan
import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.core.model.TvError
import com.chamo.controller.core.model.TvKey
import com.chamo.controller.core.model.TvState
import com.chamo.controller.protocol.api.PairingSession
import com.chamo.controller.protocol.api.TvApp
import com.chamo.controller.protocol.api.TvCommand
import com.chamo.controller.protocol.api.TvController
import com.chamo.controller.protocol.api.TvCredentials
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteDeviceInfo
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

/** Adapter de Android TV / Google TV sobre el protocolo Android TV Remote v2. */
class AndroidTvController(
    override val device: TvDevice,
    private val credentials: TvCredentials.ClientCertificate?,
    private val scope: CoroutineScope,
    private val clientName: String = "ChamoController",
    private val appVersion: String = "0.1.0",
    private val serviceName: String = "com.chamo.controller",
    // Configurables solo para poder apuntar a la TV falsa de los tests.
    internal val remotePort: Int = ANDROID_TV_REMOTE_PORT,
    internal val pairingPort: Int = ANDROID_TV_PAIRING_PORT,
) : TvController {

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _tvState = MutableStateFlow(TvState())
    override val tvState: StateFlow<TvState> = _tvState.asStateFlow()

    override val capabilities: Set<Capability> = buildSet {
        add(Capability.KEYS)
        add(Capability.VOLUME_RELATIVE)
        add(Capability.MUTE)
        add(Capability.APP_LAUNCH)
        add(Capability.CURRENT_APP)
        add(Capability.POWER_OFF)
        if (device.canWakeOnLan) add(Capability.POWER_ON_WOL)
        // Deliberadamente fuera: VOLUME_ABSOLUTE (la TV informa el nivel pero no acepta
        // fijarlo), APP_LIST (el protocolo no lista apps), TEXT_INPUT y POINTER (pendientes).
    }

    private var session: AndroidTvRemoteSession? = null
    private var pairing: AndroidTvPairingClient? = null
    private var jobs: MutableList<Job> = mutableListOf()

    override suspend fun connect() {
        val stored = credentials
        if (stored == null) {
            _state.value = ConnectionState.NeedsPairing(requiresCode = true)
            return
        }

        _state.value = ConnectionState.Connecting()
        try {
            val identity = AndroidTvIdentity.fromPkcs12(stored.pkcs12, stored.password)
            val remote = AndroidTvRemoteSession(
                host = device.host,
                identity = identity,
                pinnedServerSha256 = stored.serverCertificateSha256,
                deviceInfo = deviceInfo(),
                port = remotePort,
            )
            remote.open()
            session = remote

            // Suscribirse ANTES de arrancar el bucle: los eventos no tienen replay y
            // el "Ready" llega en cuanto la TV manda su RemoteConfigure.
            jobs += scope.launch { remote.events.collect(::onEvent) }
            remote.subscriberCount.first { it > 0 }
            jobs += scope.launch { remote.run() }
        } catch (e: Throwable) {
            _state.value = ConnectionState.Failed(toTvError(e))
        }
    }

    override suspend fun startPairing(): PairingSession {
        disconnect()
        val identity = AndroidTvIdentity.generate(clientName)
        val client = AndroidTvPairingClient(
            host = device.host,
            identity = identity,
            clientName = clientName,
            serviceName = serviceName,
            port = pairingPort,
        )
        pairing = client
        client.start()
        _state.value = ConnectionState.NeedsPairing(requiresCode = true)
        return AndroidTvPairingSession(client)
    }

    override suspend fun send(command: TvCommand): Result<Unit> = runCatching {
        when (command) {
            is TvCommand.Key -> {
                val code = AndroidTvKeyMap[command.key]
                    ?: throw UnsupportedOperationException("Tecla no soportada: ${command.key}")
                requireSession().sendKey(code, command.longPress)
            }

            is TvCommand.Volume -> {
                val code =
                    if (command.delta >= 0) RemoteKeyCode.KEYCODE_VOLUME_UP
                    else RemoteKeyCode.KEYCODE_VOLUME_DOWN
                repeat(kotlin.math.abs(command.delta)) {
                    requireSession().sendKey(code, longPress = false)
                }
            }

            is TvCommand.MuteToggle ->
                requireSession().sendKey(RemoteKeyCode.KEYCODE_VOLUME_MUTE, longPress = false)

            is TvCommand.LaunchApp -> requireSession().launchApp(command.appId)

            is TvCommand.PowerOff ->
                requireSession().sendKey(RemoteKeyCode.KEYCODE_POWER, longPress = false)

            is TvCommand.PowerOn -> {
                val mac = device.mac
                    ?: throw UnsupportedOperationException("Sin MAC no se puede encender por red")
                WakeOnLan.send(mac)
            }

            is TvCommand.SetVolume ->
                throw UnsupportedOperationException("El protocolo no permite fijar el volumen")

            is TvCommand.Text ->
                throw UnsupportedOperationException("Entrada de texto aun no implementada")

            is TvCommand.Pointer ->
                throw UnsupportedOperationException("Android TV no expone puntero")
        }
    }

    override suspend fun listApps(): Result<List<TvApp>> = Result.failure(
        UnsupportedOperationException("El protocolo de Android TV no lista apps"),
    )

    override fun disconnect() {
        jobs.forEach(Job::cancel)
        jobs = mutableListOf()
        runCatching { session?.close() }
        session = null
        runCatching { pairing?.close() }
        pairing = null
        _state.value = ConnectionState.Disconnected
    }

    private fun requireSession(): AndroidTvRemoteSession =
        session ?: throw IOException("No hay sesion abierta con la TV")

    private fun onEvent(event: SessionEvent) {
        when (event) {
            SessionEvent.Ready -> _state.value = ConnectionState.Connected
            is SessionEvent.Powered -> _tvState.update { it.copy(isOn = event.isOn) }
            is SessionEvent.Volume -> _tvState.update { it.copy(volume = event.info) }
            is SessionEvent.CurrentApp -> _tvState.update { it.copy(currentApp = event.packageName) }
            is SessionEvent.Failed ->
                _state.value = ConnectionState.Failed(TvError.Unknown(event.message))
            is SessionEvent.Closed -> _state.value = event.cause
                ?.let { ConnectionState.Failed(toTvError(it)) }
                ?: ConnectionState.Disconnected
        }
    }

    private fun toTvError(throwable: Throwable): TvError = when (throwable) {
        is BadPairingCodeException -> TvError.BadPairingCode
        is CertificateException, is SSLException -> TvError.AuthRejected
        is ConnectException, is SocketTimeoutException -> TvError.Unreachable(device.host)
        else -> TvError.Unknown(throwable.message, throwable)
    }

    private fun deviceInfo(): RemoteDeviceInfo = RemoteDeviceInfo.newBuilder()
        .setModel(clientName)
        .setVendor("Chamo")
        .setUnknown1(1)
        .setUnknown2("1")
        .setPackageName(serviceName)
        .setAppVersion(appVersion)
        .build()

    private class AndroidTvPairingSession(
        private val client: AndroidTvPairingClient,
    ) : PairingSession {

        override val requiresCode: Boolean = true

        override suspend fun submitCode(code: String): Result<TvCredentials> = runCatching {
            val outcome = client.submitCode(code)
            TvCredentials.ClientCertificate(
                pkcs12 = outcome.identity.toPkcs12(),
                password = AndroidTvIdentity.passwordOf(outcome.identity),
                serverCertificateSha256 = outcome.serverCertificateSha256,
            )
        }

        override suspend fun awaitApproval(): Result<TvCredentials> = Result.failure(
            UnsupportedOperationException("Android TV siempre pide codigo en pantalla"),
        )

        override fun cancel() = client.close()
    }
}

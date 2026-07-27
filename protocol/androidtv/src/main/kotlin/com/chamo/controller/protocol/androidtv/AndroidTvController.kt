package com.chamo.controller.protocol.androidtv

import com.chamo.controller.core.common.Backoff
import com.chamo.controller.core.common.MacExtractor
import com.chamo.controller.core.common.WakeOnLan
import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.core.model.TvError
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.security.cert.CertificateException
import javax.net.ssl.SSLException

/** Adapter de Android TV / Google TV sobre el protocolo Android TV Remote v2. */
class AndroidTvController(
    device: TvDevice,
    private val credentials: TvCredentials.ClientCertificate?,
    private val scope: CoroutineScope,
    private val clientName: String = "ChamoController",
    private val appVersion: String = "0.1.0",
    private val serviceName: String = "com.chamo.controller",
    // Configurables solo para poder apuntar a la TV falsa de los tests.
    internal val remotePort: Int = ANDROID_TV_REMOTE_PORT,
    internal val pairingPort: Int = ANDROID_TV_PAIRING_PORT,
) : TvController {

    private val _device = MutableStateFlow(device)
    override val device: StateFlow<TvDevice> = _device.asStateFlow()

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    override val state: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _tvState = MutableStateFlow(TvState())
    override val tvState: StateFlow<TvState> = _tvState.asStateFlow()

    override val capabilities: Set<Capability> = setOf(
        Capability.KEYS,
        Capability.VOLUME_RELATIVE,
        Capability.MUTE,
        Capability.APP_LAUNCH,
        Capability.CURRENT_APP,
        Capability.TEXT_INPUT,
        Capability.POWER_OFF,
        // Se declara siempre: la MAC se aprende del certificado en la primera conexion,
        // asi que para cuando el usuario pueda pulsar el boton ya se conoce.
        Capability.POWER_ON_WOL,
        // Fuera a proposito: VOLUME_ABSOLUTE (la TV informa el nivel pero no acepta
        // fijarlo), APP_LIST (el protocolo no lista apps) y POINTER (no existe).
    )

    @Volatile
    private var session: AndroidTvRemoteSession? = null

    private var pairing: AndroidTvPairingClient? = null
    private var connectionLoop: Job? = null

    @Volatile
    private var shouldStayConnected = false

    override suspend fun connect() {
        val stored = credentials
        if (stored == null) {
            _state.value = ConnectionState.NeedsPairing(requiresCode = true)
            return
        }
        if (connectionLoop?.isActive == true) return

        shouldStayConnected = true
        connectionLoop = scope.launch { runConnectionLoop(stored) }
    }

    /**
     * Mantiene la sesion viva mientras el usuario quiera estar conectado.
     *
     * Una TV que se duerme o un corte de WiFi no son un error definitivo: se reintenta
     * con backoff exponencial hasta 30 s, y al volver la TV la sesion se restablece sola.
     * Lo que si corta el bucle es una credencial rechazada, porque reintentar eso no
     * arregla nada: hay que volver a emparejar.
     */
    private suspend fun runConnectionLoop(credentials: TvCredentials.ClientCertificate) {
        val backoff = Backoff()

        while (scope.isActive && shouldStayConnected) {
            var failure: Throwable? = null
            try {
                _state.value = ConnectionState.Connecting(backoff.attempt + 1)
                runSession(credentials)
                backoff.reset()
            } catch (error: Throwable) {
                failure = error
            }

            if (!shouldStayConnected) break

            if (failure != null && isAuthFailure(failure)) {
                _state.value = ConnectionState.Failed(TvError.AuthRejected)
                shouldStayConnected = false
                break
            }

            _state.value = failure
                ?.let { ConnectionState.Failed(toTvError(it)) }
                ?: ConnectionState.Disconnected

            delay(backoff.nextDelayMillis())
        }
    }

    /** Abre la sesion y no vuelve hasta que se cierra o falla. */
    private suspend fun runSession(credentials: TvCredentials.ClientCertificate) {
        val identity = AndroidTvIdentity.fromPkcs12(credentials.pkcs12, credentials.password)
        val remote = AndroidTvRemoteSession(
            host = _device.value.host,
            identity = identity,
            pinnedServerSha256 = credentials.serverCertificateSha256,
            deviceInfo = deviceInfo(),
            port = remotePort,
        )

        try {
            remote.open()
            session = remote
            learnMacAddress(remote)

            // Suscribirse antes de arrancar el bucle: los eventos no tienen replay y
            // el "Ready" llega en cuanto la TV manda su RemoteConfigure.
            val collector = scope.launch { remote.events.collect(::onEvent) }
            remote.subscriberCount.first { it > 0 }
            try {
                remote.run()
            } finally {
                collector.cancel()
            }
        } finally {
            session = null
            remote.close()
        }
    }

    /** La MAC sale del CN del certificado de la TV; se ve en cada conexion. */
    private fun learnMacAddress(remote: AndroidTvRemoteSession) {
        val mac = MacExtractor.fromCertificateCommonName(remote.serverCommonName) ?: return
        _device.update { if (it.mac == mac) it else it.copy(mac = mac) }
    }

    override suspend fun startPairing(): PairingSession {
        disconnect()
        val identity = AndroidTvIdentity.generate(clientName)
        val client = AndroidTvPairingClient(
            host = _device.value.host,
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

            is TvCommand.LaunchApp -> requireSession().launchApp(toAppLink(command.appId))

            is TvCommand.Text -> requireSession().sendText(command.text)

            is TvCommand.PowerOff ->
                requireSession().sendKey(RemoteKeyCode.KEYCODE_POWER, longPress = false)

            is TvCommand.PowerOn -> {
                val mac = _device.value.mac ?: throw UnsupportedOperationException(
                    "Aun no se conoce la MAC de esta TV; conectate una vez con ella encendida",
                )
                WakeOnLan.send(mac)
            }

            is TvCommand.SetVolume ->
                throw UnsupportedOperationException("El protocolo no permite fijar el volumen")

            is TvCommand.Pointer ->
                throw UnsupportedOperationException("Android TV no expone puntero")
        }
    }

    override suspend fun listApps(): Result<List<TvApp>> = Result.failure(
        UnsupportedOperationException("El protocolo de Android TV no lista apps"),
    )

    override fun disconnect() {
        shouldStayConnected = false
        connectionLoop?.cancel()
        connectionLoop = null
        runCatching { session?.close() }
        session = null
        runCatching { pairing?.close() }
        pairing = null
        _state.value = ConnectionState.Disconnected
    }

    private fun requireSession(): AndroidTvRemoteSession =
        session ?: throw IOException("No hay sesion abierta con la TV")

    /**
     * `app_link` espera una URI, no un nombre de paquete pelado. Mandar el paquete tal
     * cual hace que muchas TVs cierren la sesion en vez de ignorarlo.
     *
     * `market://launch?id=<paquete>` lo resuelve el cliente de Play Store del propio
     * equipo y arranca la actividad principal de esa app; es la forma que funciona en
     * mas modelos. Si ya viene una URI (deep link), se respeta.
     */
    internal fun toAppLink(appId: String): String {
        val value = appId.trim()
        return if (value.contains("://")) value else "market://launch?id=$value"
    }

    private fun onEvent(event: SessionEvent) {
        when (event) {
            SessionEvent.Ready -> _state.value = ConnectionState.Connected
            is SessionEvent.Powered -> _tvState.update { it.copy(isOn = event.isOn) }
            is SessionEvent.Volume -> _tvState.update { it.copy(volume = event.info) }
            is SessionEvent.CurrentApp -> _tvState.update { it.copy(currentApp = event.packageName) }
            // Que la TV rechace un mensaje suelto no significa que la sesion este rota:
            // marcarla como fallida dejaba la pantalla en error con la conexion viva.
            is SessionEvent.Failed -> Unit
            // El cierre lo gestiona el bucle de reconexion, que decide si reintentar.
            is SessionEvent.Closed -> Unit
        }
    }

    private fun isAuthFailure(error: Throwable): Boolean =
        error is CertificateException || error is SSLException

    private fun toTvError(throwable: Throwable): TvError = when (throwable) {
        is BadPairingCodeException -> TvError.BadPairingCode
        is CertificateException, is SSLException -> TvError.AuthRejected
        is ConnectException, is SocketTimeoutException, is NoRouteToHostException ->
            TvError.Unreachable(_device.value.host)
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

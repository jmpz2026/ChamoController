package com.chamo.controller.remote

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chamo.controller.core.data.DeviceRepository
import com.chamo.controller.core.data.FavoriteAppsStore
import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.core.model.TvError
import com.chamo.controller.core.model.TvKey
import com.chamo.controller.core.model.TvState
import com.chamo.controller.protocol.androidtv.AndroidTvController
import com.chamo.controller.protocol.api.PairingSession
import com.chamo.controller.protocol.api.TvApp
import com.chamo.controller.protocol.api.TvCommand
import com.chamo.controller.protocol.api.TvController
import com.chamo.controller.protocol.api.TvCredentials
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RemoteUiState(
    val device: TvDevice? = null,
    val connection: ConnectionState = ConnectionState.Disconnected,
    val tv: TvState = TvState(),
    val capabilities: Set<Capability> = emptySet(),
    val savedDevices: List<TvDevice> = emptyList(),
    val favoriteApps: List<TvApp> = emptyList(),
    val pairingInProgress: Boolean = false,
    val pairingError: String? = null,
    val notice: String? = null,
) {
    val isConnected: Boolean get() = connection is ConnectionState.Connected
    val needsPairing: Boolean get() = connection is ConnectionState.NeedsPairing
}

/**
 * Une descubrimiento, credenciales guardadas y sesion con la TV.
 *
 * Mantiene un solo [TvController] vivo. Al emparejar hay que rehacerlo porque la
 * credencial se le pasa al construirlo.
 */
class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = DeviceRepository(application)
    private val favoriteApps = FavoriteAppsStore(application)

    private val _uiState = MutableStateFlow(RemoteUiState())
    val uiState: StateFlow<RemoteUiState> = _uiState.asStateFlow()

    private var controller: TvController? = null
    private var pairingSession: PairingSession? = null
    private var observers: MutableList<Job> = mutableListOf()

    init {
        viewModelScope.launch {
            val saved = repository.load()
            _uiState.update { it.copy(savedDevices = saved.map { record -> record.device }) }
        }
        viewModelScope.launch {
            _uiState.update { it.copy(favoriteApps = favoriteApps.load()) }
        }
    }

    /** Conecta con la TV elegida, usando la credencial guardada si la hay. */
    fun select(device: TvDevice) {
        teardown()
        val credentials = repository.find(device.id)?.credentials as? TvCredentials.ClientCertificate

        val newController = AndroidTvController(
            device = device,
            credentials = credentials,
            scope = viewModelScope,
        )
        controller = newController

        _uiState.update {
            it.copy(
                device = device,
                capabilities = newController.capabilities,
                pairingError = null,
                notice = null,
            )
        }

        observers += viewModelScope.launch {
            newController.state.collect { state ->
                _uiState.update { it.copy(connection = state) }
            }
        }
        observers += viewModelScope.launch {
            newController.tvState.collect { state -> _uiState.update { it.copy(tv = state) } }
        }
        observers += viewModelScope.launch {
            // El dispositivo se enriquece al conectar (la MAC sale del certificado de la
            // TV), asi que hay que volver a guardarlo o el Wake-on-LAN se perderia.
            newController.device.collect { enriched ->
                _uiState.update { it.copy(device = enriched) }
                if (enriched.mac != null && enriched.mac != device.mac) {
                    repository.find(enriched.id)?.let { record ->
                        repository.save(enriched, record.credentials)
                    }
                }
            }
        }
        viewModelScope.launch { newController.connect() }
    }

    /** Arranca el emparejamiento: tras esto la TV muestra el codigo en pantalla. */
    fun startPairing() {
        val active = controller ?: return
        _uiState.update { it.copy(pairingInProgress = true, pairingError = null) }
        viewModelScope.launch {
            runCatching { active.startPairing() }
                .onSuccess { pairingSession = it }
                .onFailure { error ->
                    _uiState.update {
                        it.copy(pairingInProgress = false, pairingError = describe(error))
                    }
                }
        }
    }

    fun submitCode(code: String) {
        val session = pairingSession ?: return
        val device = _uiState.value.device ?: return

        viewModelScope.launch {
            session.submitCode(code)
                .onSuccess { credentials ->
                    repository.save(device, credentials)
                    _uiState.update {
                        it.copy(
                            pairingInProgress = false,
                            pairingError = null,
                            savedDevices = (it.savedDevices + device).distinctBy(TvDevice::id),
                        )
                    }
                    // La credencial se inyecta al construir el controlador: hay que rehacerlo.
                    select(device)
                }
                .onFailure { error ->
                    _uiState.update { it.copy(pairingError = describe(error)) }
                }
        }
    }

    fun cancelPairing() {
        pairingSession?.cancel()
        pairingSession = null
        _uiState.update { it.copy(pairingInProgress = false, pairingError = null) }
    }

    fun press(key: TvKey, longPress: Boolean = false) =
        dispatch(TvCommand.Key(key, longPress))

    fun volume(delta: Int) = dispatch(TvCommand.Volume(delta))

    fun mute() = dispatch(TvCommand.MuteToggle)

    fun powerOn() = dispatch(TvCommand.PowerOn)

    fun sendText(text: String) {
        if (text.isEmpty()) return
        dispatch(TvCommand.Text(text))
    }

    fun launchApp(app: TvApp) = dispatch(TvCommand.LaunchApp(app.id))

    fun addFavoriteApp(id: String, name: String) {
        val cleanedId = id.trim()
        if (cleanedId.isEmpty()) return
        val app = TvApp(id = cleanedId, name = name.trim().ifEmpty { cleanedId })

        viewModelScope.launch {
            val updated = (_uiState.value.favoriteApps.filterNot { it.id == app.id } + app)
            favoriteApps.save(updated)
            _uiState.update { it.copy(favoriteApps = updated) }
        }
    }

    fun removeFavoriteApp(app: TvApp) {
        viewModelScope.launch {
            val updated = _uiState.value.favoriteApps.filterNot { it.id == app.id }
            favoriteApps.save(updated)
            _uiState.update { it.copy(favoriteApps = updated) }
        }
    }

    fun powerOff() = dispatch(TvCommand.PowerOff)

    fun forgetCurrent() {
        val device = _uiState.value.device ?: return
        viewModelScope.launch {
            repository.forget(device)
            teardown()
            _uiState.update {
                it.copy(
                    device = null,
                    connection = ConnectionState.Disconnected,
                    savedDevices = it.savedDevices.filterNot { saved -> saved.id == device.id },
                )
            }
        }
    }

    fun back() {
        teardown()
        _uiState.update {
            it.copy(device = null, connection = ConnectionState.Disconnected, notice = null)
        }
    }

    fun dismissNotice() = _uiState.update { it.copy(notice = null) }

    private fun dispatch(command: TvCommand) {
        val active = controller ?: return
        viewModelScope.launch {
            active.send(command).onFailure { error ->
                _uiState.update { it.copy(notice = describe(error)) }
            }
        }
    }

    private fun teardown() {
        observers.forEach(Job::cancel)
        observers = mutableListOf()
        pairingSession?.cancel()
        pairingSession = null
        controller?.disconnect()
        controller = null
    }

    override fun onCleared() {
        teardown()
        super.onCleared()
    }

    private fun describe(error: Throwable): String = when (error) {
        is UnsupportedOperationException -> error.message ?: "Esta TV no soporta eso"
        else -> error.message ?: error::class.simpleName ?: "Error desconocido"
    }

    companion object {
        /** Texto para el usuario a partir de un fallo de conexion. */
        fun describe(error: TvError): String = when (error) {
            is TvError.Unreachable ->
                "No se llega a ${error.host}. Comprueba que la TV esta encendida y en la misma red."
            TvError.LocalNetworkPermissionDenied ->
                "Falta el permiso de red local; sin el la app no ve nada en la red."
            TvError.AuthRejected ->
                "La TV rechazo la credencial guardada. Hay que volver a emparejar."
            TvError.BadPairingCode -> "El codigo no coincide con el que muestra la TV."
            is TvError.Disconnected -> error.reason ?: "La TV cerro la conexion."
            is TvError.Unsupported -> "No soportado: ${error.what}"
            is TvError.Unknown -> error.message ?: "Error desconocido"
        }
    }
}

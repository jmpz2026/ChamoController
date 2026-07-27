package com.chamo.controller

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.chamo.controller.core.model.TvKey
import com.chamo.controller.discovery.DiscoveryScreen
import com.chamo.controller.remote.PairingScreen
import com.chamo.controller.remote.RemoteScreen
import com.chamo.controller.remote.RemoteViewModel

class MainActivity : ComponentActivity() {

    private val remoteViewModel: RemoteViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            ChamoTheme {
                ChamoApp(remoteViewModel)
            }
        }
    }

    /**
     * Las teclas fisicas de volumen del movil controlan la TV mientras hay sesion.
     * Es lo que hace que la app se sienta un mando de verdad y no una pantalla de botones.
     */
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!remoteViewModel.uiState.value.isConnected) return super.onKeyDown(keyCode, event)

        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                remoteViewModel.volume(1)
                true
            }

            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                remoteViewModel.volume(-1)
                true
            }

            else -> super.onKeyDown(keyCode, event)
        }
    }

    /** Hay que tragarse tambien el KeyUp o el sistema mostrara su propio panel de volumen. */
    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        val handled = remoteViewModel.uiState.value.isConnected &&
            (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
        return if (handled) true else super.onKeyUp(keyCode, event)
    }
}

@Composable
private fun ChamoApp(viewModel: RemoteViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    when {
        state.device == null -> DiscoveryScreen(
            onDeviceSelected = viewModel::select,
            savedDevices = state.savedDevices,
        )

        // Se queda en emparejamiento hasta que haya credencial de verdad. Antes esto
        // dependia del estado de conexion, y un fallo al emparejar colaba al usuario
        // en el mando sin haber emparejado y sin ver el error.
        !state.hasCredentials -> PairingScreen(
            state = state,
            onStartPairing = viewModel::startPairing,
            onSubmitCode = viewModel::submitCode,
            onCancel = {
                viewModel.cancelPairing()
                viewModel.back()
            },
        )

        else -> RemoteScreen(
            state = state,
            onKey = { viewModel.press(it) },
            onVolume = viewModel::volume,
            onMute = viewModel::mute,
            onPowerOn = viewModel::powerOn,
            onPowerOff = viewModel::powerOff,
            onLaunchApp = viewModel::launchApp,
            onAddApp = viewModel::addFavoriteApp,
            onRemoveApp = viewModel::removeFavoriteApp,
            onSendText = viewModel::sendText,
            onBack = viewModel::back,
            onForget = viewModel::forgetCurrent,
        )
    }
}

@Composable
fun ChamoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = darkColorScheme(), content = content)
}

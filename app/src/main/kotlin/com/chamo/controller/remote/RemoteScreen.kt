package com.chamo.controller.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants
import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvKey

@Composable
fun RemoteScreen(
    state: RemoteUiState,
    onKey: (TvKey) -> Unit,
    onVolume: (Int) -> Unit,
    onMute: () -> Unit,
    onPowerOn: () -> Unit,
    onPowerOff: () -> Unit,
    onBack: () -> Unit,
    onForget: () -> Unit,
) {
    val view = LocalView.current
    val enabled = state.isConnected

    /** Cada pulsacion vibra: sin feedback tactil un mando en pantalla se siente muerto. */
    fun tap(action: () -> Unit) {
        view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
        action()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        StatusHeader(state)

        DpadCluster(
            enabled = enabled,
            onKey = { key -> tap { onKey(key) } },
        )

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemoteButton(Icons.Filled.ArrowBack, "Atras", enabled) { tap { onKey(TvKey.BACK) } }
            RemoteButton(Icons.Filled.Home, "Inicio", enabled) { tap { onKey(TvKey.HOME) } }
            RemoteButton(Icons.Filled.Menu, "Menu", enabled) { tap { onKey(TvKey.MENU) } }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemoteButton(
                icon = Icons.Filled.KeyboardArrowUp,
                description = "Subir volumen",
                enabled = enabled && Capability.VOLUME_RELATIVE in state.capabilities,
            ) { tap { onVolume(1) } }
            RemoteButton(
                icon = Icons.Filled.VolumeOff,
                description = "Silencio",
                enabled = enabled && Capability.MUTE in state.capabilities,
            ) { tap { onMute() } }
            RemoteButton(
                icon = Icons.Filled.KeyboardArrowDown,
                description = "Bajar volumen",
                enabled = enabled && Capability.VOLUME_RELATIVE in state.capabilities,
            ) { tap { onVolume(-1) } }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemoteButton(Icons.Filled.FastRewind, "Retroceder", enabled) {
                tap { onKey(TvKey.MEDIA_REWIND) }
            }
            RemoteButton(Icons.Filled.PlayArrow, "Reproducir o pausar", enabled) {
                tap { onKey(TvKey.MEDIA_PLAY_PAUSE) }
            }
            RemoteButton(Icons.Filled.FastForward, "Avanzar", enabled) {
                tap { onKey(TvKey.MEDIA_FAST_FORWARD) }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            RemoteButton(
                icon = Icons.Filled.PowerSettingsNew,
                description = "Apagar",
                enabled = enabled && Capability.POWER_OFF in state.capabilities,
            ) { tap { onPowerOff() } }

            // Encender no necesita sesion: va por Wake-on-LAN, con la TV apagada.
            if (Capability.POWER_ON_WOL in state.capabilities) {
                TextButton(onClick = { tap { onPowerOn() } }) { Text("Encender") }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack) { Text("Cambiar de TV") }
            TextButton(onClick = onForget) { Text("Olvidar esta TV") }
        }
    }
}

@Composable
private fun StatusHeader(state: RemoteUiState) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(state.device?.name.orEmpty(), style = MaterialTheme.typography.titleMedium)
            Text(statusText(state), style = MaterialTheme.typography.bodySmall)
            state.tv.currentApp?.let {
                Text("En pantalla: $it", style = MaterialTheme.typography.bodySmall)
            }
            state.tv.volume?.let {
                Text(
                    "Volumen ${it.level}/${it.max}${if (it.muted) " (silenciado)" else ""}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.notice?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun statusText(state: RemoteUiState): String = when (val connection = state.connection) {
    ConnectionState.Connected -> "Conectado"
    ConnectionState.Disconnected -> "Desconectado"
    is ConnectionState.Connecting -> "Conectando (intento ${connection.attempt})..."
    is ConnectionState.NeedsPairing -> "Sin emparejar"
    is ConnectionState.Failed -> RemoteViewModel.describe(connection.error)
}

@Composable
private fun DpadCluster(enabled: Boolean, onKey: (TvKey) -> Unit) {
    Card(shape = CircleShape) {
        Box(
            modifier = Modifier
                .size(260.dp)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                RemoteButton(Icons.Filled.KeyboardArrowUp, "Arriba", enabled) {
                    onKey(TvKey.DPAD_UP)
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RemoteButton(Icons.Filled.KeyboardArrowLeft, "Izquierda", enabled) {
                        onKey(TvKey.DPAD_LEFT)
                    }
                    OkButton(enabled) { onKey(TvKey.DPAD_CENTER) }
                    RemoteButton(Icons.Filled.KeyboardArrowRight, "Derecha", enabled) {
                        onKey(TvKey.DPAD_RIGHT)
                    }
                }
                RemoteButton(Icons.Filled.KeyboardArrowDown, "Abajo", enabled) {
                    onKey(TvKey.DPAD_DOWN)
                }
            }
        }
    }
}

@Composable
private fun OkButton(enabled: Boolean, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(72.dp)
            .aspectRatio(1f),
    ) {
        Text("OK", style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun RemoteButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(56.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
    ) {
        Icon(imageVector = icon, contentDescription = description)
    }
}

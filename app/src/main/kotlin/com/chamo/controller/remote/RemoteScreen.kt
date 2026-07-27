package com.chamo.controller.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants
import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvKey
import com.chamo.controller.protocol.api.TvApp

@Composable
fun RemoteScreen(
    state: RemoteUiState,
    onKey: (TvKey) -> Unit,
    onVolume: (Int) -> Unit,
    onMute: () -> Unit,
    onPowerOn: () -> Unit,
    onPowerOff: () -> Unit,
    onLaunchApp: (TvApp) -> Unit,
    onToggleApp: (TvApp) -> Unit,
    onSendText: (String) -> Unit,
    onBack: () -> Unit,
    onForget: () -> Unit,
) {
    val view = LocalView.current
    val enabled = state.isConnected
    var showApps by remember { mutableStateOf(false) }
    var showKeyboard by remember { mutableStateOf(false) }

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
                icon = Icons.Filled.Apps,
                description = "Aplicaciones",
                enabled = enabled && Capability.APP_LAUNCH in state.capabilities,
            ) { tap { showApps = true } }

            /*
             * Un solo boton de encendido, no dos: apaga si hay sesion y enciende por
             * Wake-on-LAN si no la hay, que es justo cuando la TV esta apagada y no
             * responde por IP. Por eso sigue activo aunque no haya conexion.
             */
            RemoteButton(
                icon = Icons.Filled.PowerSettingsNew,
                description = if (enabled) "Apagar" else "Encender",
                enabled = if (enabled) {
                    Capability.POWER_OFF in state.capabilities
                } else {
                    Capability.POWER_ON_WOL in state.capabilities
                },
            ) { tap { if (enabled) onPowerOff() else onPowerOn() } }

            RemoteButton(
                icon = Icons.Filled.Keyboard,
                description = "Teclado",
                enabled = enabled && Capability.TEXT_INPUT in state.capabilities,
            ) { tap { showKeyboard = true } }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            TextButton(onClick = onBack) { Text("Cambiar de TV") }
            TextButton(onClick = onForget) { Text("Olvidar esta TV") }
        }
    }

    if (showApps) {
        AppsDialog(
            apps = state.favoriteApps,
            onLaunch = {
                onLaunchApp(it)
                showApps = false
            },
            onToggle = onToggleApp,
            onDismiss = { showApps = false },
        )
    }

    if (showKeyboard) {
        KeyboardDialog(
            onSend = {
                onSendText(it)
                showKeyboard = false
            },
            onDismiss = { showKeyboard = false },
        )
    }
}

@Composable
private fun AppsDialog(
    apps: List<TvApp>,
    onLaunch: (TvApp) -> Unit,
    onToggle: (TvApp) -> Unit,
    onDismiss: () -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    val chosen = apps.map(TvApp::id).toSet()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing) "Elegir aplicaciones" else "Aplicaciones") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (editing) {
                    Text(
                        // La TV no permite preguntarle que tiene instalado, de ahi el
                        // catalogo fijo en vez de una lista real del equipo.
                        "Marca las que uses. Si alguna no esta instalada en la TV, no se abrira.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.heightIn(max = 320.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(AppCatalog.entries, key = { it.id }) { entry ->
                            val app = TvApp(id = entry.id, name = entry.name)
                            AppTile(
                                app = app,
                                selected = entry.id in chosen,
                                showSelection = true,
                                onClick = { onToggle(app) },
                            )
                        }
                    }
                } else if (apps.isEmpty()) {
                    Text(
                        "No hay ninguna app en la lista todavia.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.heightIn(max = 320.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(apps, key = { it.id }) { app ->
                            AppTile(
                                app = app,
                                selected = false,
                                showSelection = false,
                                onClick = { onLaunch(app) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { editing = !editing }) {
                Text(if (editing) "Listo" else "Editar lista")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

/** Icono cuadrado con el color de la marca y la inicial de la app. */
@Composable
private fun AppTile(
    app: TvApp,
    selected: Boolean,
    showSelection: Boolean,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(AppCatalog.colorOf(app))
                .alpha(if (showSelection && !selected) 0.35f else 1f),
            contentAlignment = Alignment.Center,
        ) {
            val icon = AppCatalog.iconOf(app)
            if (icon != null) {
                Icon(
                    painter = painterResource(icon),
                    contentDescription = app.name,
                    tint = Color.White,
                    modifier = Modifier.size(34.dp),
                )
            } else {
                // Sin glifo de marca, la inicial sobre el color corporativo.
                Text(
                    AppCatalog.initialOf(app),
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                )
            }
            if (showSelection && selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Seleccionada",
                    tint = Color.White,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp),
                )
            }
        }
        Text(
            app.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun KeyboardDialog(onSend: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Escribir en la TV") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Texto") },
                    singleLine = true,
                )
                Text(
                    "Funciona sobre el campo que este activo en la TV. Algunos teclados " +
                        "de fabricante bloquean la escritura remota.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSend(text) }, enabled = text.isNotEmpty()) { Text("Enviar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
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

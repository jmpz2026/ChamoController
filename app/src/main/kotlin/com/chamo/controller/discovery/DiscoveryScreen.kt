package com.chamo.controller.discovery

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.chamo.controller.core.discovery.LocalNetworkPermission
import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.TvDevice

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoveryScreen(
    onDeviceSelected: (TvDevice) -> Unit,
    savedDevices: List<TvDevice> = emptyList(),
    viewModel: DiscoveryViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showManualDialog by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        viewModel.onPermissionResult(results.values.all { it })
    }

    // Se pide al entrar: sin el permiso no hay nada que mostrar.
    LaunchedEffect(state.permissionGranted) {
        if (!state.permissionGranted) {
            LocalNetworkPermission.required().takeIf { it.isNotEmpty() }?.let(permissionLauncher::launch)
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("Buscar TV") }) },
        modifier = Modifier.fillMaxSize(),
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!state.permissionGranted) {
                PermissionNotice(
                    onRequest = { permissionLauncher.launch(LocalNetworkPermission.required()) },
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // Las guardadas van primero y siempre: si el router bloquea el
                // descubrimiento, siguen siendo alcanzables por su IP conocida.
                if (savedDevices.isNotEmpty()) {
                    item {
                        Text("Guardadas", style = MaterialTheme.typography.titleSmall)
                    }
                    items(savedDevices, key = { "saved-${it.id}" }) { device ->
                        DeviceCard(device = device, onClick = { onDeviceSelected(device) })
                    }
                    item {
                        Text("Encontradas en la red", style = MaterialTheme.typography.titleSmall)
                    }
                }

                val savedHosts = savedDevices.map(TvDevice::host).toSet()
                items(
                    state.devices.filterNot { it.host in savedHosts },
                    key = { it.host },
                ) { device ->
                    DeviceCard(device = device, onClick = { onDeviceSelected(device) })
                }
            }

            if (state.showEmptyHint) {
                EmptyHint(scanning = state.scanning)
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = viewModel::refresh,
                    modifier = Modifier.weight(1f),
                ) { Text("Buscar de nuevo") }

                Button(
                    onClick = { showManualDialog = true },
                    modifier = Modifier.weight(1f),
                ) { Text("Añadir por IP") }
            }
        }
    }

    if (showManualDialog) {
        ManualHostDialog(
            onDismiss = { showManualDialog = false },
            onConfirm = { host ->
                viewModel.addManual(host)
                showManualDialog = false
            },
        )
    }
}

@Composable
private fun PermissionNotice(onRequest: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text("Falta el permiso de red local", style = MaterialTheme.typography.titleMedium)
            Text(
                "Android bloquea el acceso a la red local sin este permiso. " +
                    "Sin el, la app no puede ver tu TV aunque este encendida.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onRequest) { Text("Conceder permiso") }
        }
    }
}

@Composable
private fun EmptyHint(scanning: Boolean) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (scanning) CircularProgressIndicator()
        Text(
            if (scanning) "Buscando en la red local..." else "No se encontro ninguna TV",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            "Comprueba que el movil y la TV estan en la misma red WiFi. " +
                "Si tu router aisla los dispositivos, añade la TV por IP.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun DeviceCard(device: TvDevice, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(device.name, style = MaterialTheme.typography.titleMedium)
            Text(device.host, style = MaterialTheme.typography.bodySmall)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AssistChip(onClick = onClick, label = { Text(device.brand.label()) })
                if (device.canWakeOnLan) {
                    AssistChip(onClick = onClick, label = { Text("Encendido por red") })
                }
            }
        }
    }
}

@Composable
private fun ManualHostDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var host by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Añadir TV por IP") },
        text = {
            OutlinedTextField(
                value = host,
                onValueChange = { host = it },
                label = { Text("Direccion IP") },
                placeholder = { Text("192.168.1.44") },
                singleLine = true,
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(host) }) { Text("Añadir") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

private fun Brand.label(): String = when (this) {
    Brand.ANDROID_TV -> "Android TV"
    Brand.ROKU -> "Roku"
    Brand.SAMSUNG_TIZEN -> "Samsung"
    Brand.LG_WEBOS -> "LG"
    Brand.UNKNOWN -> "Marca desconocida"
}

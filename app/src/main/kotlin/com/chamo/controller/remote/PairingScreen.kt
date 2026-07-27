package com.chamo.controller.remote

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp

/** Codigo de emparejamiento: 6 caracteres hexadecimales mostrados en la TV. */
private const val CODE_LENGTH = 6

@Composable
fun PairingScreen(
    state: RemoteUiState,
    onStartPairing: () -> Unit,
    onSubmitCode: (String) -> Unit,
    onCancel: () -> Unit,
) {
    var code by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Emparejar con ${state.device?.name.orEmpty()}", style = MaterialTheme.typography.headlineSmall)

        // El error se pinta antes de cualquier rama: si solo se mostrara mientras el
        // emparejamiento esta en curso, un fallo al arrancarlo lo dejaria invisible.
        if (state.pairingError != null) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    state.pairingError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(12.dp),
                )
            }
        }

        if (!state.pairingInProgress) {
            Text(
                "La TV mostrara un codigo de 6 caracteres en pantalla.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onStartPairing) {
                Text(if (state.pairingError != null) "Reintentar" else "Mostrar codigo en la TV")
            }
        } else {
            Text(
                "Escribe el codigo que aparece en la TV.",
                style = MaterialTheme.typography.bodyMedium,
            )

            OutlinedTextField(
                value = code,
                onValueChange = { input ->
                    // Solo hexadecimal y como mucho 6: evita mandar basura a la TV.
                    code = input.filter { it.isDigit() || it.lowercaseChar() in 'a'..'f' }
                        .take(CODE_LENGTH)
                },
                label = { Text("Codigo") },
                singleLine = true,
                isError = state.pairingError != null,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                ),
                modifier = Modifier.fillMaxWidth(),
            )

            Button(
                onClick = { onSubmitCode(code) },
                enabled = code.length == CODE_LENGTH,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Emparejar") }
        }

        TextButton(onClick = onCancel) { Text("Cancelar") }
    }
}

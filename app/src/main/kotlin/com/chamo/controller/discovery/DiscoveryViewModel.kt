package com.chamo.controller.discovery

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.chamo.controller.core.discovery.LocalNetworkPermission
import com.chamo.controller.core.discovery.TvDiscovery
import com.chamo.controller.core.model.TvDevice
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class DiscoveryUiState(
    val permissionGranted: Boolean = true,
    val permissionRequired: Boolean = false,
    val devices: List<TvDevice> = emptyList(),
    val scanning: Boolean = false,
) {
    /** Solo se avisa de "no hay nada" cuando el permiso no es el culpable. */
    val showEmptyHint: Boolean get() = permissionGranted && devices.isEmpty()
}

class DiscoveryViewModel(application: Application) : AndroidViewModel(application) {

    private val discovery = TvDiscovery(application)

    private val refreshTrigger = MutableStateFlow(0)
    private val permissionGranted = MutableStateFlow(discovery.isLocalNetworkAllowed())
    private val manualDevices = MutableStateFlow<List<TvDevice>>(emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    private val discovered: StateFlow<List<TvDevice>> =
        combine(refreshTrigger, permissionGranted) { trigger, granted -> trigger to granted }
            .flatMapLatest { (_, granted) ->
                if (granted) discovery.discover() else kotlinx.coroutines.flow.flowOf(emptyList())
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val uiState: StateFlow<DiscoveryUiState> =
        combine(discovered, manualDevices, permissionGranted) { found, manual, granted ->
            DiscoveryUiState(
                permissionGranted = granted,
                permissionRequired = LocalNetworkPermission.isEnforced(),
                devices = (manual + found).distinctBy { it.host },
                scanning = granted,
            )
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DiscoveryUiState())

    fun onPermissionResult(granted: Boolean) {
        permissionGranted.value = granted
    }

    fun refresh() {
        permissionGranted.value = discovery.isLocalNetworkAllowed()
        refreshTrigger.update { it + 1 }
    }

    fun addManual(host: String) {
        val cleaned = host.trim()
        if (cleaned.isEmpty()) return
        manualDevices.update { current ->
            if (current.any { it.host == cleaned }) current
            else current + discovery.manual(cleaned)
        }
    }
}

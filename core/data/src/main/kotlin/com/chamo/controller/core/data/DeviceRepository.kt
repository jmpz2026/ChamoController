package com.chamo.controller.core.data

import android.content.Context
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.protocol.api.TvCredentials
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * TVs guardadas, con su credencial, cifradas en el almacenamiento privado de la app.
 *
 * Un archivo por dispositivo: borrar una TV es borrar su archivo, y un registro
 * corrupto no se lleva por delante a los demas.
 */
class DeviceRepository(context: Context) {

    private val directory = File(context.filesDir, "devices").apply { mkdirs() }

    private val _devices = MutableStateFlow<List<DeviceRecord>>(emptyList())
    val devices: StateFlow<List<DeviceRecord>> = _devices.asStateFlow()

    suspend fun load(): List<DeviceRecord> = withContext(Dispatchers.IO) {
        val records = directory.listFiles()
            .orEmpty()
            .mapNotNull { file ->
                runCatching { DeviceRecordCodec.decode(KeystoreCipher.decrypt(file.readBytes())) }
                    .getOrElse {
                        // Registro ilegible (clave rotada, archivo truncado): se descarta
                        // en vez de dejar la app sin arrancar.
                        file.delete()
                        null
                    }
            }
        _devices.value = records
        records
    }

    suspend fun save(device: TvDevice, credentials: TvCredentials?): Unit =
        withContext(Dispatchers.IO) {
            val record = DeviceRecord(device, credentials)
            fileFor(device).writeBytes(KeystoreCipher.encrypt(DeviceRecordCodec.encode(record)))
            _devices.value = _devices.value.filterNot { it.device.id == device.id } + record
        }

    suspend fun forget(device: TvDevice): Unit = withContext(Dispatchers.IO) {
        fileFor(device).delete()
        _devices.value = _devices.value.filterNot { it.device.id == device.id }
    }

    fun find(deviceId: String): DeviceRecord? = _devices.value.firstOrNull {
        it.device.id == deviceId
    }

    /**
     * El id trae dos puntos (MAC) u otros caracteres que no valen en un nombre de archivo.
     * Se usa el hash y no un reemplazo caracter a caracter porque eso haria colisionar
     * ids distintos como `aa:bb` y `aa_bb`, y una TV pisaria la credencial de otra.
     */
    private fun fileFor(device: TvDevice) = File(directory, safeName(device.id))

    private fun safeName(id: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(id.toByteArray())
            .joinToString("") { "%02x".format(it) } + ".bin"
}

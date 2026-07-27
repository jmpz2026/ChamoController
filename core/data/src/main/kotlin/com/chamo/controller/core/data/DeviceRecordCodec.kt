package com.chamo.controller.core.data

import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.DiscoverySource
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.protocol.api.TvCredentials
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** Una TV guardada junto a su credencial. */
data class DeviceRecord(
    val device: TvDevice,
    val credentials: TvCredentials?,
)

/**
 * Serializacion binaria de [DeviceRecord].
 *
 * Se usa formato propio en vez de JSON porque el grueso del contenido son bytes
 * crudos (el PKCS#12 y la huella del certificado), que en JSON habria que pasar por
 * base64 y ocupan mas. Todo va con longitud por delante para poder crecer sin romper.
 *
 * Los enums se guardan por nombre, no por ordinal: reordenar el enum no debe
 * corromper lo que ya haya guardado el usuario.
 */
object DeviceRecordCodec {

    private const val VERSION = 1

    private const val CREDENTIALS_NONE = 0
    private const val CREDENTIALS_CLIENT_CERTIFICATE = 1
    private const val CREDENTIALS_TOKEN = 2
    private const val CREDENTIALS_CLIENT_KEY = 3

    fun encode(record: DeviceRecord): ByteArray {
        val buffer = ByteArrayOutputStream()
        DataOutputStream(buffer).use { out ->
            out.writeInt(VERSION)

            with(record.device) {
                out.writeUTF(id)
                out.writeUTF(name)
                out.writeUTF(brand.name)
                out.writeUTF(host)
                out.writeNullableUtf(model)
                out.writeNullableUtf(mac)
                out.writeUTF(discoveredVia.name)
            }

            when (val credentials = record.credentials) {
                null, TvCredentials.None -> out.writeInt(CREDENTIALS_NONE)

                is TvCredentials.ClientCertificate -> {
                    out.writeInt(CREDENTIALS_CLIENT_CERTIFICATE)
                    out.writeBytes(credentials.pkcs12)
                    out.writeUTF(String(credentials.password))
                    out.writeBytes(credentials.serverCertificateSha256)
                }

                is TvCredentials.Token -> {
                    out.writeInt(CREDENTIALS_TOKEN)
                    out.writeUTF(credentials.token)
                }

                is TvCredentials.ClientKey -> {
                    out.writeInt(CREDENTIALS_CLIENT_KEY)
                    out.writeUTF(credentials.clientKey)
                }
            }
        }
        return buffer.toByteArray()
    }

    fun decode(bytes: ByteArray): DeviceRecord {
        DataInputStream(bytes.inputStream()).use { input ->
            val version = input.readInt()
            if (version != VERSION) {
                throw IOException("Version de registro desconocida: $version")
            }

            val device = TvDevice(
                id = input.readUTF(),
                name = input.readUTF(),
                brand = enumOrDefault(input.readUTF(), Brand.UNKNOWN),
                host = input.readUTF(),
                model = input.readNullableUtf(),
                mac = input.readNullableUtf(),
                discoveredVia = enumOrDefault(input.readUTF(), DiscoverySource.SAVED),
            )

            val credentials = when (val kind = input.readInt()) {
                CREDENTIALS_NONE -> null

                CREDENTIALS_CLIENT_CERTIFICATE -> TvCredentials.ClientCertificate(
                    pkcs12 = input.readBytes2(),
                    password = input.readUTF().toCharArray(),
                    serverCertificateSha256 = input.readBytes2().takeIf { it.isNotEmpty() },
                )

                CREDENTIALS_TOKEN -> TvCredentials.Token(input.readUTF())
                CREDENTIALS_CLIENT_KEY -> TvCredentials.ClientKey(input.readUTF())
                else -> throw IOException("Tipo de credencial desconocido: $kind")
            }

            return DeviceRecord(device, credentials)
        }
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String, fallback: T): T =
        runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)

    private fun DataOutputStream.writeNullableUtf(value: String?) {
        writeBoolean(value != null)
        if (value != null) writeUTF(value)
    }

    private fun DataInputStream.readNullableUtf(): String? =
        if (readBoolean()) readUTF() else null

    private fun DataOutputStream.writeBytes(value: ByteArray?) {
        val bytes = value ?: ByteArray(0)
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readBytes2(): ByteArray {
        val size = readInt()
        if (size < 0) throw IOException("Longitud negativa en el registro")
        return ByteArray(size).also { readFully(it) }
    }
}

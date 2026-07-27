package com.chamo.controller.core.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.os.Build
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Cifrado de lo que se guarda en disco con una clave del Android Keystore.
 *
 * El certificado de cliente ES la credencial de la TV: quien lo copie puede controlarla.
 * La clave vive en el Keystore (no sale nunca del sistema) y se usa StrongBox cuando el
 * dispositivo lo tiene. No se pide autenticacion de usuario: la app debe poder reconectar
 * sola al arrancar.
 *
 * No se usa androidx.security-crypto porque esta obsoleta.
 */
internal object KeystoreCipher {

    private const val PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "chamo_credentials_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128

    fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.ENCRYPT_MODE, secretKey())
        }
        val encrypted = cipher.doFinal(plain)
        // El IV lo genera el proveedor; se guarda delante del texto cifrado.
        return cipher.iv + encrypted
    }

    fun decrypt(blob: ByteArray): ByteArray {
        require(blob.size > IV_BYTES) { "Blob cifrado demasiado corto" }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val payload = blob.copyOfRange(IV_BYTES, blob.size)

        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
        }
        return cipher.doFinal(payload)
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        return generateKey()
    }

    private fun generateKey(): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)

        // StrongBox no existe en todos los equipos; si falla, se reintenta sin el.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                generator.init(specBuilder().setIsStrongBoxBacked(true).build())
                return generator.generateKey()
            }
        }

        generator.init(specBuilder().build())
        return generator.generateKey()
    }

    private fun specBuilder(): KeyGenParameterSpec.Builder =
        KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
}

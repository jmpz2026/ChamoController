package com.chamo.controller.protocol.androidtv

import org.bouncycastle.asn1.x500.X500Name
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder
import org.bouncycastle.jce.provider.BouncyCastleProvider
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.Date

/**
 * Identidad del cliente frente a la TV: par RSA + certificado auto-firmado.
 *
 * El protocolo usa TLS mutuo sin CA: la TV no valida quien firma el certificado,
 * pero su huella queda ligada al secreto de emparejamiento, asi que el certificado
 * ES la credencial. Perderlo obliga a volver a emparejar.
 */
class AndroidTvIdentity private constructor(
    internal val keyStore: KeyStore,
    internal val password: CharArray,
) {

    val certificate: X509Certificate
        get() = keyStore.getCertificate(ALIAS) as X509Certificate

    internal val privateKey: PrivateKey
        get() = keyStore.getKey(ALIAS, password) as PrivateKey

    /** Serializa a PKCS#12 para guardarlo cifrado en disco. */
    fun toPkcs12(): ByteArray = ByteArrayOutputStream().use { out ->
        keyStore.store(out, password)
        out.toByteArray()
    }

    companion object {
        internal const val ALIAS = "chamo-client"

        private const val KEY_SIZE = 2048
        private const val VALIDITY_DAYS = 3650L

        /**
         * El proveedor se usa como instancia, sin registrarlo en [java.security.Security].
         * Android ya trae un proveedor llamado "BC" recortado y registrarlo otra vez
         * silenciosamente no hace nada.
         */
        private val provider = BouncyCastleProvider()

        fun generate(commonName: String = "ChamoController"): AndroidTvIdentity {
            val random = SecureRandom()
            val keyPair = KeyPairGenerator.getInstance("RSA").apply {
                initialize(KEY_SIZE, random)
            }.generateKeyPair()

            val now = Instant.now()
            val subject = X500Name("CN=$commonName")
            val builder = JcaX509v3CertificateBuilder(
                subject,
                BigInteger(64, random).abs(),
                Date.from(now.minus(1, ChronoUnit.DAYS)),
                Date.from(now.plus(VALIDITY_DAYS, ChronoUnit.DAYS)),
                subject,
                keyPair.public,
            )
            val signer = JcaContentSignerBuilder("SHA256withRSA")
                .setProvider(provider)
                .build(keyPair.private)
            val certificate = JcaX509CertificateConverter()
                .setProvider(provider)
                .getCertificate(builder.build(signer))

            val password = newPassword(random)
            val keyStore = KeyStore.getInstance("PKCS12").apply {
                load(null, null)
                setKeyEntry(ALIAS, keyPair.private, password, arrayOf(certificate))
            }
            return AndroidTvIdentity(keyStore, password)
        }

        fun fromPkcs12(bytes: ByteArray, password: CharArray): AndroidTvIdentity {
            val keyStore = KeyStore.getInstance("PKCS12").apply {
                ByteArrayInputStream(bytes).use { load(it, password) }
            }
            require(keyStore.containsAlias(ALIAS)) { "El PKCS#12 no contiene la entrada '$ALIAS'" }
            return AndroidTvIdentity(keyStore, password)
        }

        internal fun passwordOf(identity: AndroidTvIdentity): CharArray = identity.password

        private fun newPassword(random: SecureRandom): CharArray {
            val bytes = ByteArray(24)
            random.nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }.toCharArray()
        }
    }
}

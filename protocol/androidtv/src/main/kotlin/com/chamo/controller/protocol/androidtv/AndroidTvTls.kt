package com.chamo.controller.protocol.androidtv

import java.security.MessageDigest
import java.security.SecureRandom
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509TrustManager

/**
 * TLS mutuo contra la TV.
 *
 * La TV presenta un certificado auto-firmado sin nombre de host valido, asi que la
 * validacion de cadena estandar no aplica. En vez de aceptar cualquier certificado para
 * siempre, se fija (pin) la huella SHA-256 del certificado visto durante el emparejamiento:
 * a partir de ahi, otro certificado en esa IP se rechaza.
 */
internal object AndroidTvTls {

    fun connect(
        host: String,
        port: Int,
        identity: AndroidTvIdentity,
        pinnedServerSha256: ByteArray?,
        connectTimeoutMillis: Int,
        readTimeoutMillis: Int,
    ): SSLSocket {
        val keyManagerFactory =
            KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply {
                init(identity.keyStore, AndroidTvIdentity.passwordOf(identity))
            }
        val context = SSLContext.getInstance("TLS").apply {
            init(
                keyManagerFactory.keyManagers,
                arrayOf(PinningTrustManager(pinnedServerSha256)),
                SecureRandom(),
            )
        }

        val socket = context.socketFactory.createSocket() as SSLSocket
        socket.soTimeout = readTimeoutMillis
        socket.connect(java.net.InetSocketAddress(host, port), connectTimeoutMillis)
        socket.startHandshake()
        return socket
    }

    fun serverCertificate(socket: SSLSocket): X509Certificate =
        socket.session.peerCertificates.first() as X509Certificate

    fun fingerprint(certificate: X509Certificate): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(certificate.encoded)

    private class PinningTrustManager(private val pinned: ByteArray?) : X509TrustManager {

        override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            throw CertificateException("Este TrustManager es solo de cliente")
        }

        override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
            val certificate = chain?.firstOrNull()
                ?: throw CertificateException("La TV no presento certificado")
            val expected = pinned ?: return // Primer emparejamiento: aun no hay huella que comparar.
            val actual = fingerprint(certificate)
            if (!MessageDigest.isEqual(expected, actual)) {
                throw CertificateException(
                    "El certificado de la TV cambio; puede ser otro equipo en esa IP",
                )
            }
        }

        override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
    }
}

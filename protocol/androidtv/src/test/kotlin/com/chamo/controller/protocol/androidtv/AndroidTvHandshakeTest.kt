package com.chamo.controller.protocol.androidtv

import com.chamo.controller.protocol.androidtv.proto.remote.RemoteDeviceInfo
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteDirection
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Extremo a extremo contra [FakeAndroidTv]: emparejamiento real, TLS mutuo real,
 * framing real. Lo unico simulado es la TV.
 */
class AndroidTvHandshakeTest {

    private val timeoutMillis = 30_000L

    @Test
    fun `emparejamiento completo devuelve credencial y huella de la TV`(): Unit = runBlocking {
        withTimeout(timeoutMillis) {
            FakeAndroidTv().use { tv ->
                tv.start()
                val identity = AndroidTvIdentity.generate("cliente")

                newPairingClient(tv.pairingPort, identity).use { client ->
                    client.start()
                    val code = tv.awaitCode()

                    val outcome = client.submitCode(code)

                    assertEquals(6, code.length)
                    assertEquals(32, outcome.serverCertificateSha256.size)
                    assertTrue(outcome.identity.certificate.publicKey.algorithm == "RSA")
                }
            }
        }
    }

    @Test
    fun `codigo mal tecleado se rechaza en el cliente sin enviar nada`(): Unit = runBlocking {
        withTimeout(timeoutMillis) {
            FakeAndroidTv().use { tv ->
                tv.start()
                val identity = AndroidTvIdentity.generate("cliente")

                newPairingClient(tv.pairingPort, identity).use { client ->
                    client.start()
                    val code = tv.awaitCode()
                    // Cambiar el primer byte rompe el checksum local.
                    val firstByte = code.substring(0, 2).toInt(16)
                    val broken = "%02x%s".format((firstByte + 1) and 0xFF, code.substring(2))

                    assertThrows(BadPairingCodeException::class.java) {
                        runBlocking { client.submitCode(broken) }
                    }
                }
            }
        }
    }

    @Test
    fun `si la TV responde BAD_SECRET se reporta como codigo incorrecto`(): Unit = runBlocking {
        withTimeout(timeoutMillis) {
            FakeAndroidTv().use { tv ->
                tv.start()
                tv.rejectNextSecret()
                val identity = AndroidTvIdentity.generate("cliente")

                newPairingClient(tv.pairingPort, identity).use { client ->
                    client.start()
                    val code = tv.awaitCode()

                    assertThrows(BadPairingCodeException::class.java) {
                        runBlocking { client.submitCode(code) }
                    }
                }
            }
        }
    }

    @Test
    fun `la sesion contesta el handshake, responde pings y entrega teclas`(): Unit = runBlocking {
        withTimeout(timeoutMillis) {
            FakeAndroidTv().use { tv ->
                tv.start()
                val identity = AndroidTvIdentity.generate("cliente")
                val session = AndroidTvRemoteSession(
                    host = LOOPBACK,
                    identity = identity,
                    pinnedServerSha256 = null,
                    deviceInfo = deviceInfo(),
                    port = tv.remotePort,
                )

                session.use {
                    it.open()
                    val loop = launch(Dispatchers.IO) { it.run() }

                    assertTrue(
                        "la TV nunca vio completado el handshake",
                        tv.sessionReady.await(15, TimeUnit.SECONDS),
                    )

                    // El ping lo manda la TV; si no lo contestamos, corta la conexion.
                    assertEquals(42, tv.pongs.poll(15, TimeUnit.SECONDS))

                    it.sendKey(RemoteKeyCode.KEYCODE_DPAD_UP, longPress = false)
                    val key = tv.receivedKeys.poll(15, TimeUnit.SECONDS)

                    assertNotNull("no llego la tecla", key)
                    assertEquals(RemoteKeyCode.KEYCODE_DPAD_UP, key.keyCode)
                    assertEquals(RemoteDirection.SHORT, key.direction)

                    loop.cancel()
                }
            }
        }
    }

    @Test
    fun `una pulsacion larga manda START_LONG y END_LONG`(): Unit = runBlocking {
        withTimeout(timeoutMillis) {
            FakeAndroidTv().use { tv ->
                tv.start()
                val session = AndroidTvRemoteSession(
                    host = LOOPBACK,
                    identity = AndroidTvIdentity.generate("cliente"),
                    pinnedServerSha256 = null,
                    deviceInfo = deviceInfo(),
                    port = tv.remotePort,
                )

                session.use {
                    it.open()
                    val loop = launch(Dispatchers.IO) { it.run() }
                    tv.sessionReady.await(15, TimeUnit.SECONDS)

                    it.sendKey(RemoteKeyCode.KEYCODE_DPAD_CENTER, longPress = true)

                    assertEquals(
                        RemoteDirection.START_LONG,
                        tv.receivedKeys.poll(15, TimeUnit.SECONDS).direction,
                    )
                    assertEquals(
                        RemoteDirection.END_LONG,
                        tv.receivedKeys.poll(15, TimeUnit.SECONDS).direction,
                    )

                    loop.cancel()
                }
            }
        }
    }

    private fun newPairingClient(port: Int, identity: AndroidTvIdentity) =
        AndroidTvPairingClient(
            host = LOOPBACK,
            identity = identity,
            clientName = "ChamoController",
            serviceName = "com.chamo.controller",
            port = port,
        )

    private fun deviceInfo(): RemoteDeviceInfo = RemoteDeviceInfo.newBuilder()
        .setModel("ChamoPhone")
        .setVendor("Chamo")
        .setUnknown1(1)
        .setUnknown2("1")
        .setPackageName("com.chamo.controller")
        .setAppVersion("0.1.0")
        .build()

    private companion object {
        const val LOOPBACK = "127.0.0.1"
    }
}

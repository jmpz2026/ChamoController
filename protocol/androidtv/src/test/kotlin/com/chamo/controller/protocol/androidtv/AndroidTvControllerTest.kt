package com.chamo.controller.protocol.androidtv

import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.Capability
import com.chamo.controller.core.model.ConnectionState
import com.chamo.controller.core.model.TvDevice
import com.chamo.controller.core.model.TvKey
import com.chamo.controller.protocol.api.TvCommand
import com.chamo.controller.protocol.api.TvCredentials
import com.chamo.controller.protocol.androidtv.proto.remote.RemoteKeyCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Recorrido completo por la interfaz publica: emparejar, conectar, mandar tecla. */
class AndroidTvControllerTest {

    @Test
    fun `emparejar y luego conectar con la credencial guardada`(): Unit = runBlocking {
        withTimeout(60_000) {
            FakeAndroidTv().use { tv ->
                tv.start()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val device = TvDevice(
                    id = "fake",
                    name = "TV falsa",
                    brand = Brand.ANDROID_TV,
                    host = "127.0.0.1",
                    mac = "1a:2b:3c:4d:5e:6f",
                )

                // 1. Sin credencial, el controlador pide emparejar.
                val virgin = controller(device, credentials = null, tv = tv, scope = scope)
                virgin.connect()
                assertEquals(
                    ConnectionState.NeedsPairing(requiresCode = true),
                    virgin.state.value,
                )

                // 2. Emparejamiento con el codigo que la TV muestra.
                val pairingSession = virgin.startPairing()
                assertTrue(pairingSession.requiresCode)
                val credentials = pairingSession.submitCode(tv.awaitCode()).getOrThrow()
                virgin.disconnect()

                credentials as TvCredentials.ClientCertificate
                assertNotNull(credentials.serverCertificateSha256)

                // 3. Con la credencial ya se conecta y manda teclas.
                val paired = controller(device, credentials, tv, scope)
                paired.connect()

                assertEquals(
                    ConnectionState.Connected,
                    paired.state.first { it is ConnectionState.Connected },
                )
                assertTrue(paired.send(TvCommand.Key(TvKey.DPAD_LEFT)).isSuccess)

                val received = tv.receivedKeys.poll(15, TimeUnit.SECONDS)
                assertEquals(RemoteKeyCode.KEYCODE_DPAD_LEFT, received.keyCode)

                paired.disconnect()
                scope.cancel()
            }
        }
    }

    @Test
    fun `las capacidades reflejan lo que el protocolo puede de verdad`() {
        val controller = controllerFor(mac = null)

        assertTrue(Capability.KEYS in controller.capabilities)
        assertTrue(Capability.TEXT_INPUT in controller.capabilities)
        // Se declara aunque aun no se sepa la MAC: se aprende del certificado de la TV
        // en la primera conexion. Lo que falla entonces es el comando, no la capacidad.
        assertTrue(Capability.POWER_ON_WOL in controller.capabilities)
        assertFalse(
            "el protocolo no permite fijar volumen absoluto",
            Capability.VOLUME_ABSOLUTE in controller.capabilities,
        )
        assertFalse(
            "el protocolo no lista apps",
            Capability.APP_LIST in controller.capabilities,
        )
        assertFalse(
            "Android TV no expone puntero",
            Capability.POINTER in controller.capabilities,
        )
    }

    @Test
    fun `si la TV corta la conexion la sesion se restablece sola`(): Unit = runBlocking {
        withTimeout(90_000) {
            FakeAndroidTv().use { tv ->
                tv.start()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val device = TvDevice(
                    id = "fake-reconnect",
                    name = "TV falsa",
                    brand = Brand.ANDROID_TV,
                    host = "127.0.0.1",
                )

                val virgin = controller(device, credentials = null, tv = tv, scope = scope)
                virgin.connect()
                val credentials = virgin.startPairing()
                    .submitCode(tv.awaitCode())
                    .getOrThrow() as TvCredentials.ClientCertificate
                virgin.disconnect()

                val paired = controller(device, credentials, tv, scope)
                paired.connect()
                paired.state.first { it is ConnectionState.Connected }
                assertEquals(1, tv.sessionCount.get())

                // La TV se duerme y tira la conexion.
                tv.dropConnection()

                paired.state.first { it !is ConnectionState.Connected }
                paired.state.first { it is ConnectionState.Connected }

                assertTrue(
                    "deberia haber abierto una segunda sesion",
                    tv.sessionCount.get() >= 2,
                )

                paired.disconnect()
                scope.cancel()
            }
        }
    }

    @Test
    fun `la MAC se aprende del certificado de la TV para el Wake-on-LAN`(): Unit = runBlocking {
        withTimeout(60_000) {
            FakeAndroidTv(serverName = "atvremote/darcy/darcy/TV/AA:BB:CC:DD:EE:FF").use { tv ->
                tv.start()
                val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
                val device = TvDevice(
                    id = "fake-mac",
                    name = "TV falsa",
                    brand = Brand.ANDROID_TV,
                    host = "127.0.0.1",
                    mac = null,
                )

                val virgin = controller(device, credentials = null, tv = tv, scope = scope)
                virgin.connect()
                val credentials = virgin.startPairing()
                    .submitCode(tv.awaitCode())
                    .getOrThrow() as TvCredentials.ClientCertificate
                virgin.disconnect()

                val paired = controller(device, credentials, tv, scope)
                paired.connect()
                paired.state.first { it is ConnectionState.Connected }

                assertEquals("aa:bb:cc:dd:ee:ff", paired.device.first { it.mac != null }.mac)

                paired.disconnect()
                scope.cancel()
            }
        }
    }

    @Test
    fun `comandos no soportados fallan sin tumbar la sesion`(): Unit = runBlocking {
        val controller = controllerFor(mac = null)

        assertTrue(controller.send(TvCommand.SetVolume(10)).isFailure)
        assertTrue(controller.send(TvCommand.Pointer(1f, 1f)).isFailure)
        assertTrue(controller.send(TvCommand.Text("hola")).isFailure)
        // Sin MAC no hay encendido por red.
        assertTrue(controller.send(TvCommand.PowerOn).isFailure)
    }

    private fun controllerFor(mac: String?) = AndroidTvController(
        device = TvDevice(
            id = "x",
            name = "TV",
            brand = Brand.ANDROID_TV,
            host = "127.0.0.1",
            mac = mac,
        ),
        credentials = null,
        scope = CoroutineScope(SupervisorJob()),
    )

    private fun controller(
        device: TvDevice,
        credentials: TvCredentials.ClientCertificate?,
        tv: FakeAndroidTv,
        scope: CoroutineScope,
    ) = AndroidTvController(
        device = device,
        credentials = credentials,
        scope = scope,
        remotePort = tv.remotePort,
        pairingPort = tv.pairingPort,
    )
}

package com.chamo.controller.protocol.androidtv

import com.chamo.controller.core.model.Brand
import com.chamo.controller.core.model.TvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * El formato del enlace importa mas de lo que parece: un nombre de paquete pelado
 * hace que la TV cierre la sesion en vez de ignorar el mensaje.
 */
class AppLinkTest {

    private val controller = AndroidTvController(
        device = TvDevice(id = "x", name = "TV", brand = Brand.ANDROID_TV, host = "127.0.0.1"),
        credentials = null,
        scope = CoroutineScope(SupervisorJob()),
    )

    @Test
    fun `un nombre de paquete se envuelve como URI de Play Store`() {
        assertEquals(
            "market://launch?id=com.netflix.ninja",
            controller.toAppLink("com.netflix.ninja"),
        )
    }

    @Test
    fun `un deep link se respeta tal cual`() {
        assertEquals(
            "https://www.netflix.com/title/80100172",
            controller.toAppLink("https://www.netflix.com/title/80100172"),
        )
        assertEquals("netflix://", controller.toAppLink("netflix://"))
    }

    @Test
    fun `los espacios sobrantes no rompen el enlace`() {
        assertEquals(
            "market://launch?id=com.spotify.tv.android",
            controller.toAppLink("  com.spotify.tv.android  "),
        )
    }
}

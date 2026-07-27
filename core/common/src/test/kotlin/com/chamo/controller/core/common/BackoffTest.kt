package com.chamo.controller.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackoffTest {

    @Test
    fun `crece exponencialmente desde el valor inicial`() {
        val backoff = Backoff(initialMillis = 100, maxMillis = 30_000, jitter = 0.0)

        assertEquals(100L, backoff.nextDelayMillis())
        assertEquals(200L, backoff.nextDelayMillis())
        assertEquals(400L, backoff.nextDelayMillis())
        assertEquals(800L, backoff.nextDelayMillis())
    }

    @Test
    fun `nunca supera el tope`() {
        val backoff = Backoff(initialMillis = 100, maxMillis = 30_000, jitter = 0.0)
        repeat(50) { backoff.nextDelayMillis() }

        assertEquals(30_000L, backoff.nextDelayMillis())
    }

    @Test
    fun `el jitter mantiene el retardo dentro de la banda esperada`() {
        val backoff = Backoff(initialMillis = 1_000, maxMillis = 30_000, jitter = 0.2)

        val delay = backoff.nextDelayMillis()

        assertTrue("retardo fuera de banda: $delay", delay in 800..1_200)
    }

    @Test
    fun `reset vuelve a empezar`() {
        val backoff = Backoff(initialMillis = 100, jitter = 0.0)
        repeat(5) { backoff.nextDelayMillis() }

        backoff.reset()

        assertEquals(0, backoff.attempt)
        assertEquals(100L, backoff.nextDelayMillis())
    }
}

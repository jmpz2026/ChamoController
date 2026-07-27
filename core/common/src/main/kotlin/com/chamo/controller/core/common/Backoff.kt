package com.chamo.controller.core.common

import kotlin.math.min
import kotlin.random.Random

/**
 * Backoff exponencial para reconexion.
 *
 * Arranca en 100 ms y tapa en 30 s, igual que la implementacion de referencia del
 * protocolo de Android TV. El jitter evita que varios clientes reconecten a la vez
 * cuando la TV vuelve de reposo.
 */
class Backoff(
    private val initialMillis: Long = 100,
    private val maxMillis: Long = 30_000,
    private val factor: Double = 2.0,
    private val jitter: Double = 0.2,
) {
    var attempt: Int = 0
        private set

    fun nextDelayMillis(): Long {
        val raw = initialMillis * Math.pow(factor, attempt.toDouble())
        attempt++
        val capped = min(raw, maxMillis.toDouble())
        val spread = capped * jitter
        // Sin jitter el rango seria vacio y Random.nextDouble lanzaria.
        val offset = if (spread > 0.0) Random.nextDouble(-spread, spread) else 0.0
        return (capped + offset).toLong().coerceIn(0, maxMillis)
    }

    fun reset() {
        attempt = 0
    }
}

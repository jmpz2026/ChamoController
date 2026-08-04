import Foundation

/// Backoff exponencial para reconexion.
///
/// Arranca en 100 ms y tapa en 30 s, igual que la implementacion de referencia del
/// protocolo de Android TV. El jitter evita que varios clientes reconecten a la vez
/// cuando la TV vuelve de reposo.
final class Backoff {
    private let initialMillis: Double
    private let maxMillis: Double
    private let factor: Double
    private let jitter: Double

    private(set) var attempt: Int = 0

    init(
        initialMillis: Double = 100,
        maxMillis: Double = 30_000,
        factor: Double = 2.0,
        jitter: Double = 0.2
    ) {
        self.initialMillis = initialMillis
        self.maxMillis = maxMillis
        self.factor = factor
        self.jitter = jitter
    }

    /// Milisegundos que hay que esperar antes del siguiente intento.
    func nextDelayMillis() -> UInt64 {
        let raw = initialMillis * pow(factor, Double(attempt))
        attempt += 1
        let capped = min(raw, maxMillis)
        let spread = capped * jitter
        // Sin jitter el rango seria vacio.
        let offset = spread > 0 ? Double.random(in: -spread...spread) : 0
        return UInt64(min(max(capped + offset, 0), maxMillis))
    }

    func reset() {
        attempt = 0
    }
}

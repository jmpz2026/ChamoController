import Foundation

/// Bandera de "esto ya se hizo", segura entre hilos.
///
/// Los callbacks de Network.framework llegan por su cola y pueden repetirse: una
/// conexion que falla despues de estar lista, un timeout que salta a la vez que el
/// handler de estado. Reanudar dos veces una continuation revienta el proceso, asi que
/// hace falta un cierre atomico. Un `var` capturado no vale: en Swift 6 mutarlo desde
/// codigo concurrente es error, no advertencia.
final class OnceFlag: @unchecked Sendable {

    private let lock = NSLock()
    private var fired = false

    /// Devuelve true solo la primera vez que se llama.
    func claim() -> Bool {
        lock.lock()
        defer { lock.unlock() }
        if fired { return false }
        fired = true
        return true
    }
}

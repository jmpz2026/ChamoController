import Foundation

/// Puerto de emparejamiento del Android TV Remote Service.
let androidTvPairingPort: UInt16 = 6467

/// Puerto de la sesion de control.
let androidTvRemotePort: UInt16 = 6466

/// Servicio mDNS que anuncian las TVs con el Android TV Remote Service.
let androidTvMdnsService = "_androidtvremote2._tcp"

/// El codigo que la TV muestra en pantalla: 6 caracteres hexadecimales.
let pairingCodeLength = 6

/// Constante magica que la TV espera en RemoteConfigure.code1 y en la respuesta a
/// RemoteSetActive. Sale de la ingenieria inversa de la app oficial; no tiene significado
/// documentado, pero la TV rechaza la sesion sin ella.
let remoteMagic: Int32 = 622

/// Errores del adapter que la UI distingue.
enum AndroidTvError: Error, LocalizedError {
    /// El codigo tecleado no cuadra con el que mostro la TV.
    case badPairingCode(String)
    /// La TV rechazo el emparejamiento por algo distinto a un codigo mal tecleado.
    case pairingFailed(String)
    /// La credencial guardada ya no vale: hay que volver a emparejar.
    case authRejected(String)
    case unreachable(String)
    case io(String)
    case unsupported(String)

    var errorDescription: String? {
        switch self {
        case let .badPairingCode(message),
             let .pairingFailed(message),
             let .authRejected(message),
             let .unreachable(message),
             let .io(message),
             let .unsupported(message):
            return message
        }
    }
}

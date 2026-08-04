import Darwin
import Foundation

/// Encendido por red.
///
/// Una TV apagada no responde a nada por IP, asi que el unico camino es el paquete
/// magico: 6 bytes 0xFF seguidos de la MAC repetida 16 veces, en broadcast UDP.
/// Requiere que el usuario active WoWLAN / "encendido por red" en la TV.
///
/// Va con sockets BSD y no con Network.framework porque `NWConnection` no expone
/// `SO_BROADCAST`, y sin esa opcion el envio a 255.255.255.255 falla con EACCES.
enum WakeOnLan {

    /// Puerto habitual del paquete magico. Algunos equipos escuchan tambien en 7.
    static let defaultPort: UInt16 = 9

    enum Failure: Error {
        case invalidMac(String)
        case socketFailed(String)
    }

    static func send(
        mac: String,
        broadcastAddress: String = "255.255.255.255",
        port: UInt16 = defaultPort
    ) throws {
        let macBytes = try parseMac(mac)
        var payload = [UInt8](repeating: 0xFF, count: 6)
        for _ in 0..<16 { payload.append(contentsOf: macBytes) }

        let handle = socket(AF_INET, SOCK_DGRAM, 0)
        guard handle >= 0 else { throw Failure.socketFailed("no se pudo abrir el socket UDP") }
        defer { close(handle) }

        var enabled: Int32 = 1
        guard setsockopt(
            handle, SOL_SOCKET, SO_BROADCAST, &enabled, socklen_t(MemoryLayout<Int32>.size)
        ) == 0 else {
            throw Failure.socketFailed("el sistema no permitio el broadcast")
        }

        var address = sockaddr_in()
        address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        address.sin_family = sa_family_t(AF_INET)
        address.sin_port = port.bigEndian
        guard inet_pton(AF_INET, broadcastAddress, &address.sin_addr) == 1 else {
            throw Failure.socketFailed("direccion de broadcast invalida: \(broadcastAddress)")
        }

        let sent = withUnsafePointer(to: &address) { pointer in
            pointer.withMemoryRebound(to: sockaddr.self, capacity: 1) { sockPointer in
                sendto(
                    handle,
                    payload,
                    payload.count,
                    0,
                    sockPointer,
                    socklen_t(MemoryLayout<sockaddr_in>.size)
                )
            }
        }
        guard sent == payload.count else {
            throw Failure.socketFailed("el paquete magico no salio (errno \(errno))")
        }
    }

    /// Acepta separadores `:` o `-`, o sin separador.
    static func parseMac(_ mac: String) throws -> [UInt8] {
        let cleaned = mac
            .replacingOccurrences(of: ":", with: "")
            .replacingOccurrences(of: "-", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleaned.count == 12 else { throw Failure.invalidMac(mac) }

        var bytes: [UInt8] = []
        var index = cleaned.startIndex
        while index < cleaned.endIndex {
            let next = cleaned.index(index, offsetBy: 2)
            guard let byte = UInt8(cleaned[index..<next], radix: 16) else {
                throw Failure.invalidMac(mac)
            }
            bytes.append(byte)
            index = next
        }
        return bytes
    }
}

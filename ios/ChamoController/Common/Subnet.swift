import Darwin
import Foundation

/// Enumeracion de la subred local para el sondeo dirigido.
///
/// Solo se enumeran redes razonablemente pequenas: barrer un /16 son 65.000 hosts y
/// ademas de inutil parece un escaneo hostil en la red del usuario.
enum Subnet {

    /// Prefijo minimo aceptado: /22 son 1.022 hosts.
    static let minPrefixLength = 22

    /// Direccion IPv4 del telefono en la red actual, con su prefijo.
    struct Local {
        var address: String
        var prefixLength: Int
    }

    /// Direcciones a sondear, excluyendo la de red, la de broadcast y la propia.
    /// Devuelve lista vacia si la red es demasiado grande o el prefijo no tiene sentido.
    static func hosts(ipv4: String, prefixLength: Int) -> [String] {
        guard prefixLength >= minPrefixLength, prefixLength <= 30 else { return [] }
        guard let selfValue = toUInt32(ipv4) else { return [] }

        let mask = prefixLength == 0 ? 0 : UInt32.max << (32 - UInt32(prefixLength))
        let network = selfValue & mask
        let broadcast = network | ~mask

        guard broadcast > network + 1 else { return [] }
        return ((network + 1)..<broadcast)
            .filter { $0 != selfValue }
            .map(toIpv4)
    }

    static func toUInt32(_ ipv4: String) -> UInt32? {
        let parts = ipv4.split(separator: ".")
        guard parts.count == 4 else { return nil }
        var result: UInt32 = 0
        for part in parts {
            guard let octet = UInt32(part), octet <= 255 else { return nil }
            result = (result << 8) | octet
        }
        return result
    }

    static func toIpv4(_ value: UInt32) -> String {
        "\((value >> 24) & 0xFF).\((value >> 16) & 0xFF).\((value >> 8) & 0xFF).\(value & 0xFF)"
    }

    /// Interfaz WiFi del telefono. `en0` en dispositivo real; en simulador puede ser otra.
    static func localIPv4() -> Local? {
        var head: UnsafeMutablePointer<ifaddrs>?
        guard getifaddrs(&head) == 0, let first = head else { return nil }
        defer { freeifaddrs(head) }

        var candidate: Local?
        for pointer in sequence(first: first, next: { $0.pointee.ifa_next }) {
            let interface = pointer.pointee
            guard let addr = interface.ifa_addr,
                  addr.pointee.sa_family == UInt8(AF_INET),
                  interface.ifa_flags & UInt32(IFF_LOOPBACK) == 0,
                  let netmask = interface.ifa_netmask else { continue }

            let name = String(cString: interface.ifa_name)
            guard let address = ipv4String(addr) else { continue }
            let prefix = prefixLength(of: netmask)

            let local = Local(address: address, prefixLength: prefix)
            // en0 es la WiFi; si aparece, gana a cualquier otra interfaz.
            if name == "en0" { return local }
            if candidate == nil { candidate = local }
        }
        return candidate
    }

    private static func ipv4String(_ addr: UnsafeMutablePointer<sockaddr>) -> String? {
        var buffer = [CChar](repeating: 0, count: Int(INET_ADDRSTRLEN))
        let result = addr.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { pointer -> String? in
            var sin = pointer.pointee.sin_addr
            guard inet_ntop(AF_INET, &sin, &buffer, socklen_t(INET_ADDRSTRLEN)) != nil else {
                return nil
            }
            return String(cString: buffer)
        }
        return result
    }

    private static func prefixLength(of netmask: UnsafeMutablePointer<sockaddr>) -> Int {
        netmask.withMemoryRebound(to: sockaddr_in.self, capacity: 1) { pointer in
            let mask = UInt32(bigEndian: pointer.pointee.sin_addr.s_addr)
            return mask.nonzeroBitCount
        }
    }
}

import Foundation

/// Constructor y lector DER minimos.
///
/// Hace falta porque iOS no trae ninguna API para *emitir* un certificado X.509: el
/// Security framework sabe leerlos y usarlos, pero el auto-firmado que el protocolo
/// exige hay que armarlo byte a byte.
enum Der {

    // MARK: - Escritura

    static func length(_ count: Int) -> Data {
        if count < 0x80 { return Data([UInt8(count)]) }

        var value = count
        var bytes: [UInt8] = []
        while value > 0 {
            bytes.insert(UInt8(value & 0xFF), at: 0)
            value >>= 8
        }
        return Data([0x80 | UInt8(bytes.count)] + bytes)
    }

    static func tagged(_ tag: UInt8, _ content: Data) -> Data {
        var data = Data([tag])
        data.append(length(content.count))
        data.append(content)
        return data
    }

    static func sequence(_ parts: [Data]) -> Data {
        tagged(0x30, parts.reduce(Data(), +))
    }

    static func set(_ parts: [Data]) -> Data {
        tagged(0x31, parts.reduce(Data(), +))
    }

    /// INTEGER con relleno de signo: si el bit alto esta puesto, DER exige un 0x00 delante.
    static func integer(_ bytes: Data) -> Data {
        var value = Data(bytes.drop { $0 == 0 })
        if value.isEmpty { value = Data([0]) }
        if let first = value.first, first & 0x80 != 0 {
            value.insert(0, at: 0)
        }
        return tagged(0x02, value)
    }

    static func integer(_ value: Int) -> Data {
        var remaining = value
        var bytes: [UInt8] = []
        repeat {
            bytes.insert(UInt8(remaining & 0xFF), at: 0)
            remaining >>= 8
        } while remaining > 0
        return integer(Data(bytes))
    }

    static func bitString(_ content: Data) -> Data {
        var padded = Data([0x00]) // cero bits sin usar
        padded.append(content)
        return tagged(0x03, padded)
    }

    static func objectIdentifier(_ components: [UInt64]) -> Data {
        var bytes: [UInt8] = [UInt8(components[0] * 40 + components[1])]
        for component in components.dropFirst(2) {
            var chunk: [UInt8] = [UInt8(component & 0x7F)]
            var remaining = component >> 7
            while remaining > 0 {
                chunk.insert(UInt8(remaining & 0x7F | 0x80), at: 0)
                remaining >>= 7
            }
            bytes.append(contentsOf: chunk)
        }
        return tagged(0x06, Data(bytes))
    }

    static func utf8String(_ value: String) -> Data {
        tagged(0x0C, Data(value.utf8))
    }

    static func utcTime(_ date: Date) -> Data {
        let formatter = DateFormatter()
        formatter.dateFormat = "yyMMddHHmmss'Z'"
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.locale = Locale(identifier: "en_US_POSIX")
        return tagged(0x17, Data(formatter.string(from: date).utf8))
    }

    static func null() -> Data {
        Data([0x05, 0x00])
    }

    static func explicit(_ index: UInt8, _ content: Data) -> Data {
        tagged(0xA0 | index, content)
    }

    // MARK: - Lectura

    struct Element {
        let tag: UInt8
        let content: Data
        /// Byte siguiente al elemento, dentro del buffer original.
        let end: Int
    }

    /// Lee un elemento TLV a partir de `offset`.
    static func read(_ data: Data, at offset: Int) -> Element? {
        let bytes = [UInt8](data)
        guard offset + 1 < bytes.count else { return nil }

        let tag = bytes[offset]
        var index = offset + 1
        var length = Int(bytes[index])
        index += 1

        if length & 0x80 != 0 {
            let count = length & 0x7F
            guard count > 0, index + count <= bytes.count else { return nil }
            length = 0
            for _ in 0..<count {
                length = (length << 8) | Int(bytes[index])
                index += 1
            }
        }
        guard index + length <= bytes.count else { return nil }
        return Element(tag: tag, content: Data(bytes[index..<(index + length)]), end: index + length)
    }

    /// Los dos INTEGER de un `RSAPublicKey` PKCS#1, ya sin el byte de signo.
    ///
    /// El protocolo hashea modulo y exponente como enteros sin signo, asi que el 0x00
    /// que DER anade cuando el bit alto esta puesto sobra aqui.
    static func rsaComponents(pkcs1PublicKey: Data) -> (modulus: Data, exponent: Data)? {
        guard let sequence = read(pkcs1PublicKey, at: 0), sequence.tag == 0x30,
              let modulus = read(sequence.content, at: 0), modulus.tag == 0x02,
              let exponent = read(sequence.content, at: modulus.end), exponent.tag == 0x02
        else { return nil }

        return (unsigned(modulus.content), unsigned(exponent.content))
    }

    static func unsigned(_ value: Data) -> Data {
        var bytes = value
        while bytes.count > 1, bytes.first == 0 {
            bytes.removeFirst()
        }
        return bytes
    }
}

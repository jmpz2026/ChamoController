import CryptoKit
import Foundation

/// Calculo del secreto de emparejamiento.
///
/// SHA-256 sobre, en este orden exacto: modulo del certificado cliente, exponente del
/// cliente, modulo del servidor, exponente del servidor, y los 2 ultimos bytes del codigo.
/// Los primeros 2 caracteres del codigo (= primer byte) no se hashean: son un checksum
/// que debe coincidir con el primer byte del hash. Si no coincide, el usuario escribio mal
/// el codigo y no hace falta ni molestar a la TV.
///
/// Todos los enteros van big-endian y sin byte de signo.
enum PairingSecret {

    static func compute(
        clientCertificate: Data,
        serverCertificate: Data,
        code: String
    ) throws -> Data {
        let codeBytes = try parseCode(code)

        guard let client = AndroidTvIdentity.rsaComponents(certificateDer: clientCertificate) else {
            throw AndroidTvError.pairingFailed("El certificado cliente no es RSA")
        }
        guard let server = AndroidTvIdentity.rsaComponents(certificateDer: serverCertificate) else {
            throw AndroidTvError.pairingFailed("El certificado de la TV no es RSA")
        }

        var digest = SHA256()
        digest.update(data: client.modulus)
        digest.update(data: client.exponent)
        digest.update(data: server.modulus)
        digest.update(data: server.exponent)
        digest.update(data: codeBytes.dropFirst())
        let hash = Data(digest.finalize())

        guard hash.first == codeBytes.first else {
            throw AndroidTvError.badPairingCode("El codigo no coincide con el mostrado en la TV")
        }
        return hash
    }

    /// Convierte los 6 caracteres hex en 3 bytes.
    static func parseCode(_ code: String) throws -> Data {
        let trimmed = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard trimmed.count == pairingCodeLength else {
            throw AndroidTvError.badPairingCode(
                "El codigo debe tener \(pairingCodeLength) caracteres, llegaron \(trimmed.count)"
            )
        }

        var bytes = Data()
        var index = trimmed.startIndex
        while index < trimmed.endIndex {
            let next = trimmed.index(index, offsetBy: 2)
            guard let byte = UInt8(trimmed[index..<next], radix: 16) else {
                throw AndroidTvError.badPairingCode("El codigo solo admite hexadecimal: \(trimmed)")
            }
            bytes.append(byte)
            index = next
        }
        return bytes
    }
}

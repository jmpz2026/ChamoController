import CryptoKit
import Foundation
import Network
import Security

/// Canal TLS mutuo contra la TV, con el framing del protocolo encima.
///
/// La TV presenta un certificado auto-firmado sin nombre de host valido, asi que la
/// validacion de cadena estandar no aplica. En vez de aceptar cualquier certificado para
/// siempre, se fija (pin) la huella SHA-256 del certificado visto durante el emparejamiento:
/// a partir de ahi, otro certificado en esa IP se rechaza.
///
/// El framing es el de Android TV Remote v2: prefijo de longitud varint y payload.
actor TlsChannel {

    /// Tope defensivo: ningun mensaje legitimo del protocolo se acerca a esto.
    private static let maxMessageBytes = 1 << 20

    /// El certificado lo entrega el bloque de verificacion, que corre en otra cola.
    private final class CertificateBox: @unchecked Sendable {
        private let lock = NSLock()
        private var stored: Data?

        var value: Data? {
            lock.lock()
            defer { lock.unlock() }
            return stored
        }

        func set(_ data: Data) {
            lock.lock()
            stored = data
            lock.unlock()
        }
    }

    /// Cola compartida para los callbacks de Network.framework. Es de la clase y no de
    /// la instancia porque hace falta antes de que el inicializador termine.
    private static let callbackQueue = DispatchQueue(label: "com.chamo.controller.tls")

    private let connection: NWConnection
    private let certificateBox: CertificateBox
    private var buffer = Data()
    private var closed = false

    /// Certificado que presento la TV, en DER. Disponible tras `connect()`.
    var serverCertificate: Data? { certificateBox.value }

    init(host: String, port: UInt16, identity: SecIdentity, pinnedSha256: Data?, connectTimeout: Int = 10) {
        let box = CertificateBox()
        certificateBox = box

        let options = NWProtocolTLS.Options()
        let secOptions = options.securityProtocolOptions

        sec_protocol_options_set_min_tls_protocol_version(secOptions, .TLSv12)

        // Identidad de cliente: el certificado ES la credencial, la TV no valida cadena.
        if let secIdentity = sec_identity_create(identity) {
            sec_protocol_options_set_local_identity(secOptions, secIdentity)
            sec_protocol_options_set_challenge_block(
                secOptions,
                { _, complete in complete(secIdentity) },
                Self.callbackQueue
            )
        }

        sec_protocol_options_set_verify_block(
            secOptions,
            { _, trust, complete in
                let secTrust = sec_trust_copy_ref(trust).takeRetainedValue()
                guard let leaf = Self.leafCertificate(of: secTrust) else {
                    complete(false)
                    return
                }
                let der = SecCertificateCopyData(leaf) as Data
                box.set(der)

                guard let pinned = pinnedSha256 else {
                    // Primer emparejamiento: aun no hay huella que comparar.
                    complete(true)
                    return
                }
                let actual = Data(SHA256.hash(data: der))
                complete(actual == pinned)
            },
            Self.callbackQueue
        )

        let tcp = NWProtocolTCP.Options()
        tcp.connectionTimeout = connectTimeout
        tcp.noDelay = true

        let parameters = NWParameters(tls: options, tcp: tcp)
        // Sin esto, iOS puede intentar salir por datos moviles y la TV esta en la LAN.
        parameters.prohibitedInterfaceTypes = [.cellular]

        connection = NWConnection(
            host: NWEndpoint.Host(host),
            port: NWEndpoint.Port(rawValue: port)!,
            using: parameters
        )
    }

    private static func leafCertificate(of trust: SecTrust) -> SecCertificate? {
        if #available(iOS 15.0, *) {
            let chain = SecTrustCopyCertificateChain(trust) as? [SecCertificate]
            return chain?.first
        }
        return SecTrustGetCertificateAtIndex(trust, 0)
    }

    /// Conecta y completa el handshake. Vuelve cuando la TV ya acepta mensajes.
    func connect() async throws {
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            var resumed = false
            connection.stateUpdateHandler = { state in
                guard !resumed else { return }
                switch state {
                case .ready:
                    resumed = true
                    continuation.resume()
                case let .failed(error):
                    resumed = true
                    continuation.resume(throwing: Self.translate(error))
                case .cancelled:
                    resumed = true
                    continuation.resume(throwing: AndroidTvError.io("Conexion cancelada"))
                default:
                    break
                }
            }
            connection.start(queue: Self.callbackQueue)
        }
    }

    /// Los errores de TLS y los de red se cuentan distinto: uno obliga a reemparejar,
    /// el otro solo a reintentar.
    private static func translate(_ error: NWError) -> AndroidTvError {
        switch error {
        case let .tls(status):
            return .authRejected("La TV rechazo la conexion segura (TLS \(status))")
        case let .posix(code):
            switch code {
            case .ECONNREFUSED, .EHOSTUNREACH, .ENETUNREACH, .ETIMEDOUT, .EHOSTDOWN:
                return .unreachable("No se llega a la TV (\(code))")
            default:
                return .io("Fallo de red: \(code)")
            }
        default:
            return .io("Fallo de red: \(error.localizedDescription)")
        }
    }

    // MARK: - Framing

    /// Escribe un mensaje con su prefijo de longitud varint.
    func writeMessage(_ payload: Data) async throws {
        var framed = Self.varint(UInt64(payload.count))
        framed.append(payload)
        try await send(framed)
    }

    /// Lee un mensaje completo. Devuelve nil si el flujo termino limpiamente.
    func readMessage() async throws -> Data? {
        guard let length = try await readVarint() else { return nil }
        guard length <= Self.maxMessageBytes else {
            throw AndroidTvError.io("Longitud de mensaje fuera de rango: \(length)")
        }
        try await fill(upTo: length)
        let message = buffer.prefix(length)
        buffer.removeFirst(length)
        return Data(message)
    }

    private static func varint(_ value: UInt64) -> Data {
        var data = Data()
        var remaining = value
        while true {
            if remaining & ~0x7F == 0 {
                data.append(UInt8(remaining))
                return data
            }
            data.append(UInt8(remaining & 0x7F | 0x80))
            remaining >>= 7
        }
    }

    /// Devuelve nil en EOF limpio antes del primer byte.
    private func readVarint() async throws -> Int? {
        var result = 0
        var shift = 0
        var consumed = 0

        while shift < 32 {
            if buffer.count <= consumed {
                guard try await receiveChunk() else {
                    if consumed == 0 && buffer.isEmpty { return nil }
                    throw AndroidTvError.io("varint truncado")
                }
                continue
            }
            let byte = buffer[buffer.startIndex + consumed]
            consumed += 1
            result |= Int(byte & 0x7F) << shift
            if byte & 0x80 == 0 {
                buffer.removeFirst(consumed)
                return result
            }
            shift += 7
        }
        throw AndroidTvError.io("varint demasiado largo")
    }

    /// Un chunk TCP puede traer varios mensajes o medio mensaje.
    private func fill(upTo length: Int) async throws {
        while buffer.count < length {
            guard try await receiveChunk() else {
                throw AndroidTvError.io("Mensaje truncado: \(buffer.count) de \(length) bytes")
            }
        }
    }

    /// Devuelve false si la TV cerro el flujo.
    private func receiveChunk() async throws -> Bool {
        let chunk: Data? = try await withCheckedThrowingContinuation { continuation in
            connection.receive(minimumIncompleteLength: 1, maximumLength: 64 * 1024) {
                data, _, isComplete, error in
                if let error {
                    continuation.resume(throwing: Self.translate(error))
                } else if let data, !data.isEmpty {
                    continuation.resume(returning: data)
                } else if isComplete {
                    continuation.resume(returning: nil)
                } else {
                    continuation.resume(returning: Data())
                }
            }
        }
        guard let chunk else { return false }
        buffer.append(chunk)
        return true
    }

    private func send(_ data: Data) async throws {
        guard !closed else { throw AndroidTvError.io("Conexion cerrada") }
        try await withCheckedThrowingContinuation { (continuation: CheckedContinuation<Void, Error>) in
            connection.send(content: data, completion: .contentProcessed { error in
                if let error {
                    continuation.resume(throwing: Self.translate(error))
                } else {
                    continuation.resume()
                }
            })
        }
    }

    func close() {
        guard !closed else { return }
        closed = true
        connection.stateUpdateHandler = nil
        connection.cancel()
    }
}

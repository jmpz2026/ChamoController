import CryptoKit
import Foundation
import Security

/// Resultado de un emparejamiento correcto: lo que hay que persistir.
struct PairingOutcome {
    let keychainLabel: String
    let serverCertificateSha256: Data
}

/// Emparejamiento contra el puerto 6467.
///
/// Secuencia: PairingRequest -> Ack -> PairingOption -> Option -> PairingConfiguration ->
/// ConfigurationAck (aqui la TV muestra el codigo) -> PairingSecret -> SecretAck.
///
/// La instancia es de un solo uso: `close()` al terminar o al cancelar.
actor AndroidTvPairingClient {

    private let host: String
    private let port: UInt16
    private let identity: SecIdentity
    private let keychainLabel: String
    private let clientName: String
    private let serviceName: String

    private var channel: TlsChannel?
    private var serverCertificate: Data?

    init(
        host: String,
        identity: SecIdentity,
        keychainLabel: String,
        clientName: String,
        serviceName: String,
        port: UInt16 = androidTvPairingPort
    ) {
        self.host = host
        self.identity = identity
        self.keychainLabel = keychainLabel
        self.clientName = clientName
        self.serviceName = serviceName
        self.port = port
    }

    /// Conecta y avanza hasta que la TV muestra el codigo en pantalla.
    /// Al volver de esta llamada el usuario ya puede leer los 6 caracteres.
    func start() async throws {
        // Sin pin: durante el emparejamiento es la primera vez que vemos este certificado.
        let channel = TlsChannel(host: host, port: port, identity: identity, pinnedSha256: nil)
        self.channel = channel
        try await channel.connect()

        guard let certificate = await channel.serverCertificate else {
            throw AndroidTvError.pairingFailed("La TV no presento certificado")
        }
        serverCertificate = certificate

        try await channel.writeMessage(
            Pairing.request(clientName: clientName, serviceName: serviceName)
        )
        try await expect("PairingRequestAck", .requestAck)

        try await channel.writeMessage(Pairing.option())
        try await expect("PairingOption", .option)

        try await channel.writeMessage(Pairing.configuration())
        try await expect("PairingConfigurationAck", .configurationAck)
    }

    /// Entrega el codigo mostrado en la TV.
    ///
    /// Lanza `badPairingCode` si el checksum local ya delata un error de tecleo,
    /// o si la TV responde STATUS_BAD_SECRET.
    func submitCode(_ code: String) async throws -> PairingOutcome {
        guard let channel, let serverCertificate else {
            throw AndroidTvError.pairingFailed("submitCode() sin start() previo")
        }
        guard let clientCertificate = AndroidTvIdentity.certificateDer(of: identity) else {
            throw AndroidTvError.pairingFailed("No se pudo leer el certificado del cliente")
        }

        let secret = try PairingSecret.compute(
            clientCertificate: clientCertificate,
            serverCertificate: serverCertificate,
            code: code
        )

        try await channel.writeMessage(Pairing.secret(secret))
        try await expect("PairingSecretAck", .secretAck)

        return PairingOutcome(
            keychainLabel: keychainLabel,
            serverCertificateSha256: Data(SHA256.hash(data: serverCertificate))
        )
    }

    func close() async {
        await channel?.close()
        channel = nil
    }

    private func expect(_ what: String, _ content: Pairing.Content) async throws {
        guard let channel else { throw AndroidTvError.io("Conexion de emparejamiento cerrada") }
        guard let raw = try await channel.readMessage() else {
            throw AndroidTvError.pairingFailed("La TV corto la conexion esperando \(what)")
        }
        let message = try Pairing.decode(raw)

        switch message.status {
        case .ok:
            break
        case .badSecret:
            throw AndroidTvError.badPairingCode("La TV rechazo el codigo")
        case .badConfiguration:
            throw AndroidTvError.pairingFailed("La TV rechazo la configuracion de emparejamiento")
        default:
            throw AndroidTvError.pairingFailed(
                "La TV respondio \(message.status) esperando \(what)"
            )
        }

        guard message.has(content) else {
            throw AndroidTvError.pairingFailed("Se esperaba \(what) y llego otro mensaje")
        }
    }
}

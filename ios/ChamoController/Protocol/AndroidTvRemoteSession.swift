import Foundation
import Security

/// Sesion de control contra el puerto 6466.
///
/// Ojo con la direccion del handshake: aqui el cliente es reactivo. La TV manda
/// RemoteConfigure y RemoteSetActive, y nosotros contestamos; no al reves. Y los
/// RemotePingRequest hay que responderlos siempre o la TV cierra la conexion.
actor AndroidTvRemoteSession {

    /// Novedades que la TV empuja durante la sesion.
    enum Event {
        /// Handshake completo: la TV acepta comandos.
        case ready
        case powered(Bool)
        case volume(VolumeInfo)
        case currentApp(String)
        case failed(String)
        case closed
    }

    private let host: String
    private let port: UInt16
    private let identity: SecIdentity
    private let pinnedServerSha256: Data?
    private let deviceInfo: Remote.DeviceInfo

    private var channel: TlsChannel?
    private var closed = false

    /// Nombre distinguido del certificado de la TV; de ahi sale su MAC.
    private(set) var serverCommonName: String?

    /// Contadores de IME que publica la TV; hacen falta para que acepte texto.
    private var imeCounter: Int32 = 0
    private var imeFieldCounter: Int32 = 0

    init(
        host: String,
        identity: SecIdentity,
        pinnedServerSha256: Data?,
        deviceInfo: Remote.DeviceInfo,
        port: UInt16 = androidTvRemotePort
    ) {
        self.host = host
        self.identity = identity
        self.pinnedServerSha256 = pinnedServerSha256
        self.deviceInfo = deviceInfo
        self.port = port
    }

    func open() async throws {
        let channel = TlsChannel(
            host: host,
            port: port,
            identity: identity,
            pinnedSha256: pinnedServerSha256
        )
        self.channel = channel
        try await channel.connect()

        // La MAC de la TV viaja en el CN de su certificado. Es la unica fuente fiable
        // que tenemos para Wake-on-LAN, y se ve en cada conexion, no solo al emparejar.
        if let certificate = await channel.serverCertificate {
            serverCommonName = AndroidTvIdentity.commonName(certificateDer: certificate)
        }
    }

    /// Bucle de lectura. Vuelve cuando la sesion se cierra o falla, devolviendo la causa
    /// (nil si el cierre fue limpio o pedido por nosotros).
    @discardableResult
    func run(onEvent: @escaping @Sendable (Event) -> Void) async -> Error? {
        guard let channel else {
            onEvent(.closed)
            return AndroidTvError.io("run() sin open() previo")
        }

        var cause: Error?
        do {
            while !closed {
                guard let raw = try await channel.readMessage() else { break }
                try await handle(Remote.decode(raw), onEvent: onEvent)
            }
        } catch {
            if !closed { cause = error }
        }
        onEvent(.closed)
        return cause
    }

    func sendKey(_ key: RemoteKeyCode, longPress: Bool) async throws {
        if longPress {
            try await send(Remote.keyInject(key, direction: .startLong))
            try await send(Remote.keyInject(key, direction: .endLong))
        } else {
            try await send(Remote.keyInject(key, direction: .short))
        }
    }

    /// Escribe texto en el campo activo de la TV.
    ///
    /// Los contadores no se inventan: la TV los va publicando en sus mensajes de IME y
    /// hay que devolverlos tal cual, o el texto se ignora. Si aun no ha llegado ninguno,
    /// se mandan a cero, que es lo que hace la implementacion de referencia.
    func sendText(_ text: String) async throws {
        try await send(
            Remote.imeBatchEdit(text: text, imeCounter: imeCounter, fieldCounter: imeFieldCounter)
        )
    }

    func launchApp(_ appLink: String) async throws {
        try await send(Remote.appLinkLaunch(appLink))
    }

    func close() async {
        closed = true
        await channel?.close()
        channel = nil
    }

    private func send(_ payload: Data) async throws {
        guard let channel, !closed else { throw AndroidTvError.io("Sesion cerrada") }
        try await channel.writeMessage(payload)
    }

    private func handle(_ message: Remote.Incoming, onEvent: @Sendable (Event) -> Void) async throws {
        switch message {
        case .configure:
            try await send(Remote.configure(deviceInfo: deviceInfo))
            onEvent(.ready)

        case .setActive:
            try await send(Remote.setActive())

        case let .ping(val1):
            try await send(Remote.pingResponse(val1: val1))

        case let .started(isOn):
            onEvent(.powered(isOn))

        case let .volume(info):
            onEvent(.volume(info))

        case let .imeCounters(imeCounter, fieldCounter):
            self.imeCounter = imeCounter
            self.imeFieldCounter = fieldCounter

        case let .currentApp(packageName, imeCounter, fieldCounter):
            // Sirve de reserva cuando la TV aun no ha mandado ningun batch edit.
            self.imeCounter = imeCounter
            self.imeFieldCounter = fieldCounter
            if !packageName.isEmpty { onEvent(.currentApp(packageName)) }

        case .error:
            // RemoteError.message no es texto: es el RemoteMessage que la TV rechazo.
            onEvent(.failed("La TV rechazo un mensaje"))

        case .other:
            break
        }
    }
}

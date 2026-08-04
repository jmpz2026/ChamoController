import Foundation
import Security

/// Adapter de Android TV / Google TV sobre el protocolo Android TV Remote v2.
///
/// Vive en el hilo principal porque publica directamente a SwiftUI; el trabajo de red
/// esta en los actores `TlsChannel` y `AndroidTvRemoteSession`.
@MainActor
final class AndroidTvController: ObservableObject {

    @Published private(set) var device: TvDevice
    @Published private(set) var state: ConnectionState = .disconnected
    @Published private(set) var tvState = TvState()

    /// Lo que esta marca soporta de verdad. La UI deshabilita el resto.
    ///
    /// Fuera a proposito: volumen absoluto (la TV informa el nivel pero no acepta
    /// fijarlo), lista de apps (el protocolo no las enumera) y puntero (no existe).
    let capabilities: Set<Capability> = [
        .keys, .volumeRelative, .mute, .appLaunch, .currentApp,
        .textInput, .powerOff,
        // Se declara siempre: la MAC se aprende del certificado en la primera conexion.
        .powerOnWol,
    ]

    private let credentials: TvCredentials?
    private let clientName: String
    private let appVersion: String
    private let serviceName: String
    private let remotePort: UInt16
    private let pairingPort: UInt16

    private var session: AndroidTvRemoteSession?
    private var pairing: AndroidTvPairingClient?
    private var connectionLoop: Task<Void, Never>?
    private var shouldStayConnected = false

    /// Se avisa cuando el dispositivo gana datos (la MAC) para poder re-guardarlo.
    var onDeviceEnriched: ((TvDevice) -> Void)?

    init(
        device: TvDevice,
        credentials: TvCredentials?,
        clientName: String = "ChamoController",
        appVersion: String = "0.1.0",
        serviceName: String = "com.chamo.controller",
        remotePort: UInt16 = androidTvRemotePort,
        pairingPort: UInt16 = androidTvPairingPort
    ) {
        self.device = device
        self.credentials = credentials
        self.clientName = clientName
        self.appVersion = appVersion
        self.serviceName = serviceName
        self.remotePort = remotePort
        self.pairingPort = pairingPort
    }

    var hasCredentials: Bool { credentials != nil }

    func connect() {
        guard let credentials else {
            state = .needsPairing(requiresCode: true)
            return
        }
        guard connectionLoop == nil else { return }

        shouldStayConnected = true
        connectionLoop = Task { [weak self] in
            await self?.runConnectionLoop(credentials)
        }
    }

    /// Mantiene la sesion viva mientras el usuario quiera estar conectado.
    ///
    /// Una TV que se duerme o un corte de WiFi no son un error definitivo: se reintenta
    /// con backoff exponencial hasta 30 s, y al volver la TV la sesion se restablece sola.
    /// Lo que si corta el bucle es una credencial rechazada, porque reintentar eso no
    /// arregla nada: hay que volver a emparejar.
    private func runConnectionLoop(_ credentials: TvCredentials) async {
        let backoff = Backoff()

        while !Task.isCancelled && shouldStayConnected {
            var failure: Error?
            state = .connecting(attempt: backoff.attempt + 1)
            do {
                try await runSession(credentials)
                backoff.reset()
            } catch {
                failure = error
            }

            if !shouldStayConnected { break }

            if let failure, isAuthFailure(failure) {
                state = .failed(message: describe(failure))
                shouldStayConnected = false
                break
            }

            state = failure.map { .failed(message: describe($0)) } ?? .disconnected
            try? await Task.sleep(nanoseconds: backoff.nextDelayMillis() * 1_000_000)
        }
        connectionLoop = nil
    }

    /// Abre la sesion y no vuelve hasta que se cierra o falla.
    private func runSession(_ credentials: TvCredentials) async throws {
        guard let identity = AndroidTvIdentity.load(label: credentials.keychainLabel) else {
            throw AndroidTvError.authRejected("La credencial guardada ya no esta en el Keychain")
        }

        let remote = AndroidTvRemoteSession(
            host: device.host,
            identity: identity,
            pinnedServerSha256: credentials.serverCertificateSha256,
            deviceInfo: Remote.DeviceInfo(
                model: clientName,
                vendor: "Chamo",
                packageName: serviceName,
                appVersion: appVersion
            ),
            port: remotePort
        )

        do {
            try await remote.open()
            session = remote
            await learnMacAddress(from: remote)

            let cause = await remote.run { [weak self] event in
                Task { @MainActor [weak self] in self?.onEvent(event) }
            }
            session = nil
            await remote.close()
            if let cause { throw cause }
        } catch {
            session = nil
            await remote.close()
            throw error
        }
    }

    /// La MAC sale del CN del certificado de la TV; se ve en cada conexion.
    private func learnMacAddress(from remote: AndroidTvRemoteSession) async {
        guard let mac = MacExtractor.fromCertificateCommonName(await remote.serverCommonName),
              device.mac != mac else { return }
        device.mac = mac
        onDeviceEnriched?(device)
    }

    /// Arranca el emparejamiento: tras esto la TV muestra el codigo en pantalla.
    func startPairing() async throws -> AndroidTvPairingClient {
        disconnect()

        let label = "chamo-\(device.id)"
        let identity = try AndroidTvIdentity.generate(label: label, commonName: clientName)
        let client = AndroidTvPairingClient(
            host: device.host,
            identity: identity,
            keychainLabel: label,
            clientName: clientName,
            serviceName: serviceName,
            port: pairingPort
        )
        pairing = client
        try await client.start()
        state = .needsPairing(requiresCode: true)
        return client
    }

    func send(_ command: TvCommand) async throws {
        switch command {
        case let .key(key, longPress):
            guard let code = AndroidTvKeyMap.code(for: key) else {
                throw AndroidTvError.unsupported("Tecla no soportada: \(key)")
            }
            try await requireSession().sendKey(code, longPress: longPress)

        case let .volume(delta):
            let code: RemoteKeyCode = delta >= 0 ? .volumeUp : .volumeDown
            for _ in 0..<abs(delta) {
                try await requireSession().sendKey(code, longPress: false)
            }

        case .muteToggle:
            try await requireSession().sendKey(.volumeMute, longPress: false)

        case let .launchApp(appId):
            try await requireSession().launchApp(Self.appLink(for: appId))

        case let .text(text):
            guard !text.isEmpty else { return }
            try await requireSession().sendText(text)

        case .powerOff:
            try await requireSession().sendKey(.power, longPress: false)

        case .powerOn:
            guard let mac = device.mac else {
                throw AndroidTvError.unsupported(
                    "Aun no se conoce la MAC de esta TV; conectate una vez con ella encendida"
                )
            }
            try WakeOnLan.send(mac: mac)
        }
    }

    func disconnect() {
        shouldStayConnected = false
        connectionLoop?.cancel()
        connectionLoop = nil

        let closing = session
        let closingPairing = pairing
        session = nil
        pairing = nil
        Task {
            await closing?.close()
            await closingPairing?.close()
        }
        state = .disconnected
    }

    private func requireSession() throws -> AndroidTvRemoteSession {
        guard let session else { throw AndroidTvError.io("No hay sesion abierta con la TV") }
        return session
    }

    /// `app_link` espera una URI, no un nombre de paquete pelado. Mandar el paquete tal
    /// cual hace que muchas TVs cierren la sesion en vez de ignorarlo.
    ///
    /// `market://launch?id=<paquete>` lo resuelve el cliente de Play Store del propio
    /// equipo y arranca la actividad principal de esa app; es la forma que funciona en
    /// mas modelos. Si ya viene una URI (deep link), se respeta.
    nonisolated static func appLink(for appId: String) -> String {
        let value = appId.trimmingCharacters(in: .whitespacesAndNewlines)
        return value.contains("://") ? value : "market://launch?id=\(value)"
    }

    private func onEvent(_ event: AndroidTvRemoteSession.Event) {
        switch event {
        case .ready:
            state = .connected
        case let .powered(isOn):
            tvState.isOn = isOn
        case let .volume(info):
            tvState.volume = info
        case let .currentApp(packageName):
            tvState.currentApp = packageName
        // Que la TV rechace un mensaje suelto no significa que la sesion este rota.
        case .failed:
            break
        // El cierre lo gestiona el bucle de reconexion, que decide si reintentar.
        case .closed:
            break
        }
    }

    private func isAuthFailure(_ error: Error) -> Bool {
        guard let tvError = error as? AndroidTvError else { return false }
        if case .authRejected = tvError { return true }
        return false
    }

    /// Texto para el usuario a partir de un fallo.
    func describe(_ error: Error) -> String {
        switch error as? AndroidTvError {
        case .badPairingCode:
            return "El codigo no coincide con el que muestra la TV. Vuelve a intentarlo."
        case .authRejected:
            return "La TV rechazo la conexion segura. Si ya estaba emparejada con esta app, "
                + "borra ChamoController en Ajustes de la TV y vuelve a emparejar."
        case .unreachable:
            return "No responde \(device.host). Comprueba que la TV esta encendida, en la "
                + "misma red, y que tiene el servicio de mando a distancia activo."
        case let .unsupported(message):
            return message
        case let .pairingFailed(message), let .io(message):
            return message
        case .none:
            return error.localizedDescription
        }
    }
}

/// Traduce teclas neutras a los codigos del protocolo, que son espejo de
/// `android.view.KeyEvent`.
///
/// Lo que no este en este mapa se considera no soportado y la UI lo deshabilita.
enum AndroidTvKeyMap {

    private static let map: [TvKey: RemoteKeyCode] = [
        .dpadUp: .dpadUp, .dpadDown: .dpadDown, .dpadLeft: .dpadLeft,
        .dpadRight: .dpadRight, .dpadCenter: .dpadCenter,

        .back: .back, .home: .home, .menu: .menu, .info: .info, .guide: .guide,

        .volumeUp: .volumeUp, .volumeDown: .volumeDown, .mute: .volumeMute,

        .channelUp: .channelUp, .channelDown: .channelDown,

        .mediaPlayPause: .mediaPlayPause, .mediaPlay: .mediaPlay, .mediaPause: .mediaPause,
        .mediaStop: .mediaStop, .mediaNext: .mediaNext, .mediaPrevious: .mediaPrevious,
        .mediaRewind: .mediaRewind, .mediaFastForward: .mediaFastForward,
        .mediaRecord: .mediaRecord,

        .power: .power, .inputSource: .tvInput,
        .inputHdmi1: .tvInputHdmi1, .inputHdmi2: .tvInputHdmi2,
        .inputHdmi3: .tvInputHdmi3, .inputHdmi4: .tvInputHdmi4,

        .search: .search, .assistant: .assist, .settings: .settings,

        .num0: .num0, .num1: .num1, .num2: .num2, .num3: .num3, .num4: .num4,
        .num5: .num5, .num6: .num6, .num7: .num7, .num8: .num8, .num9: .num9,

        .colorRed: .progRed, .colorGreen: .progGreen,
        .colorYellow: .progYellow, .colorBlue: .progBlue,
    ]

    static var supportedKeys: Set<TvKey> { Set(map.keys) }

    static func code(for key: TvKey) -> RemoteKeyCode? { map[key] }
}

import Combine
import Foundation

/// Une descubrimiento, credenciales guardadas y sesion con la TV.
///
/// Mantiene un solo `AndroidTvController` vivo. Al emparejar hay que rehacerlo porque
/// la credencial se le pasa al construirlo.
@MainActor
final class RemoteModel: ObservableObject {

    @Published private(set) var device: TvDevice?
    @Published private(set) var connection: ConnectionState = .disconnected
    @Published private(set) var tv = TvState()
    @Published private(set) var savedDevices: [TvDevice] = []
    @Published private(set) var favoriteApps: [TvApp] = []
    @Published private(set) var capabilities: Set<Capability> = []

    /// Si hay credencial guardada para esta TV. La navegacion se ata a esto y no al
    /// estado de conexion: los estados de conexion son transitorios y un fallo al
    /// emparejar dejaba de cumplir la condicion, colando al usuario en el mando.
    @Published private(set) var hasCredentials = false

    @Published private(set) var pairingInProgress = false
    @Published var pairingError: String?
    @Published var notice: String?

    let discovery = TvDiscovery()

    private let repository = DeviceRepository()
    private let favorites = FavoriteAppsStore()

    private var controller: AndroidTvController?
    private var pairingSession: AndroidTvPairingClient?
    private var observers: Set<AnyCancellable> = []

    var isConnected: Bool { connection == .connected }

    var needsPairing: Bool {
        if case .needsPairing = connection { return true }
        return false
    }

    init() {
        savedDevices = repository.load().map(\.device)
        favoriteApps = favorites.load()
        discovery.seed(savedDevices)
    }

    // MARK: - Conexion

    /// Conecta con la TV elegida, usando la credencial guardada si la hay.
    func select(_ device: TvDevice) {
        teardown()

        let credentials = repository.find(id: device.id)?.credentials
        let controller = AndroidTvController(device: device, credentials: credentials)
        self.controller = controller

        self.device = device
        capabilities = controller.capabilities
        hasCredentials = credentials != nil
        pairingError = nil
        notice = nil

        controller.$state
            .receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.connection = $0 }
            .store(in: &observers)

        controller.$tvState
            .receive(on: DispatchQueue.main)
            .sink { [weak self] in self?.tv = $0 }
            .store(in: &observers)

        // El dispositivo se enriquece al conectar (la MAC sale del certificado de la
        // TV), asi que hay que volver a guardarlo o el Wake-on-LAN se perderia.
        controller.onDeviceEnriched = { [weak self] enriched in
            guard let self else { return }
            self.device = enriched
            guard self.repository.find(id: enriched.id) != nil else { return }
            self.repository.save(device: enriched, credentials: nil)
            self.savedDevices = self.repository.load().map(\.device)
        }

        controller.connect()
    }

    func back() {
        teardown()
        device = nil
        connection = .disconnected
        notice = nil
    }

    func forgetCurrent() {
        guard let device else { return }
        repository.forget(device: device)
        teardown()
        self.device = nil
        connection = .disconnected
        hasCredentials = false
        savedDevices = savedDevices.filter { $0.id != device.id }
    }

    // MARK: - Emparejamiento

    /// Arranca el emparejamiento: tras esto la TV muestra el codigo en pantalla.
    func startPairing() {
        guard let controller else { return }
        pairingInProgress = true
        pairingError = nil

        Task {
            do {
                pairingSession = try await controller.startPairing()
            } catch {
                pairingInProgress = false
                pairingError = controller.describe(error)
            }
        }
    }

    func submitCode(_ code: String) {
        guard let session = pairingSession, let device, let controller else { return }

        Task {
            do {
                let outcome = try await session.submitCode(code)
                let credentials = TvCredentials(
                    keychainLabel: outcome.keychainLabel,
                    serverCertificateSha256: outcome.serverCertificateSha256
                )
                repository.save(device: device, credentials: credentials)
                savedDevices = repository.load().map(\.device)

                pairingInProgress = false
                pairingError = nil
                hasCredentials = true
                await session.close()
                pairingSession = nil
                // La credencial se inyecta al construir el controlador: hay que rehacerlo.
                select(device)
            } catch {
                pairingError = controller.describe(error)
            }
        }
    }

    func cancelPairing() {
        let session = pairingSession
        pairingSession = nil
        pairingInProgress = false
        pairingError = nil
        Task { await session?.close() }
    }

    // MARK: - Comandos

    func press(_ key: TvKey, longPress: Bool = false) { dispatch(.key(key, longPress: longPress)) }

    func volume(_ delta: Int) { dispatch(.volume(delta: delta)) }

    func mute() { dispatch(.muteToggle) }

    func powerOn() { dispatch(.powerOn) }

    func powerOff() { dispatch(.powerOff) }

    func sendText(_ text: String) {
        guard !text.isEmpty else { return }
        dispatch(.text(text))
    }

    func launch(_ app: TvApp) { dispatch(.launchApp(appId: app.id)) }

    /// Anade o quita la app de la lista del usuario, segun si ya estaba.
    func toggleFavorite(_ app: TvApp) {
        if favoriteApps.contains(where: { $0.id == app.id }) {
            favoriteApps.removeAll { $0.id == app.id }
        } else {
            favoriteApps.append(app)
        }
        favorites.save(favoriteApps)
    }

    private func dispatch(_ command: TvCommand) {
        guard let controller else { return }
        Task {
            do {
                try await controller.send(command)
            } catch {
                notice = controller.describe(error)
            }
        }
    }

    private func teardown() {
        observers.removeAll()
        let session = pairingSession
        pairingSession = nil
        pairingInProgress = false
        controller?.disconnect()
        controller = nil
        Task { await session?.close() }
    }
}

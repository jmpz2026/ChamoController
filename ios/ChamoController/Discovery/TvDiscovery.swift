import Foundation
import Network

/// Descubrimiento de TVs en la red local.
///
/// Dos fuentes, porque ninguna basta sola: mDNS es la buena (da nombre y modelo) pero
/// hay routers domesticos que filtran multicast o aislan clientes; para esos queda el
/// sondeo del puerto 6466 por la subred. Y siempre la IP a mano como ultimo recurso.
///
/// Requiere `NSLocalNetworkUsageDescription` y `NSBonjourServices` en el Info.plist:
/// sin eso iOS deniega el descubrimiento sin avisar y la lista sale vacia.
@MainActor
final class TvDiscovery: ObservableObject {

    @Published private(set) var devices: [TvDevice] = []
    @Published private(set) var isScanning = false

    private var browser: NWBrowser?
    private var probeTask: Task<Void, Never>?

    func start() {
        stop()
        isScanning = true
        startBonjour()
        probeTask = Task { await probeSubnet() }
    }

    func stop() {
        browser?.cancel()
        browser = nil
        probeTask?.cancel()
        probeTask = nil
        isScanning = false
    }

    /// Anade una TV escrita a mano. Gana a cualquier dato descubierto.
    func addManual(host: String) {
        let trimmed = host.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return }
        merge(
            TvDevice(
                id: trimmed,
                name: trimmed,
                brand: .androidTv,
                host: trimmed,
                discoveredVia: .manual
            )
        )
    }

    func seed(_ saved: [TvDevice]) {
        for device in saved {
            merge(TvDevice(
                id: device.id,
                name: device.name,
                brand: device.brand,
                host: device.host,
                model: device.model,
                mac: device.mac,
                discoveredVia: .saved
            ))
        }
    }

    // MARK: - mDNS

    private func startBonjour() {
        let parameters = NWParameters()
        parameters.includePeerToPeer = false

        let browser = NWBrowser(
            for: .bonjourWithTXTRecord(type: androidTvMdnsService, domain: nil),
            using: parameters
        )
        browser.browseResultsChangedHandler = { [weak self] results, _ in
            for result in results {
                Task { @MainActor [weak self] in await self?.handle(result) }
            }
        }
        browser.start(queue: .main)
        self.browser = browser
    }

    private func handle(_ result: NWBrowser.Result) async {
        guard case let .service(name, _, _, _) = result.endpoint else { return }

        var friendlyName = name
        var model: String?
        var mac: String?
        var identifier = name

        if case let .bonjour(txt) = result.metadata {
            if let value = txt["fn"], !value.isEmpty { friendlyName = value }
            model = txt["md"]
            mac = MacExtractor.findIn(txt["bt"])
            if let value = txt["id"], !value.isEmpty { identifier = value }
        }

        // Bonjour da un endpoint por nombre; la IP hay que sacarla abriendo la conexion.
        guard let host = await resolveAddress(of: result.endpoint) else { return }

        merge(
            TvDevice(
                id: mac ?? identifier,
                name: friendlyName,
                brand: .androidTv,
                host: host,
                model: model,
                mac: mac,
                discoveredVia: .mdns
            )
        )
    }

    private func resolveAddress(of endpoint: NWEndpoint) async -> String? {
        await withCheckedContinuation { continuation in
            let connection = NWConnection(to: endpoint, using: .tcp)
            let once = OnceFlag()

            let finish: @Sendable (String?) -> Void = { host in
                guard once.claim() else { return }
                connection.cancel()
                continuation.resume(returning: host)
            }

            connection.stateUpdateHandler = { state in
                switch state {
                case .ready:
                    guard case let .hostPort(host, _)? = connection.currentPath?.remoteEndpoint
                    else {
                        finish(nil)
                        return
                    }
                    finish(Self.ipv4String(host))
                case .failed, .cancelled:
                    finish(nil)
                default:
                    break
                }
            }
            connection.start(queue: .global())

            DispatchQueue.global().asyncAfter(deadline: .now() + 5) { finish(nil) }
        }
    }

    /// `nonisolated` porque se llama desde el callback de `NWConnection`, que corre en su
    /// propia cola y no en el hilo principal donde vive esta clase.
    nonisolated private static func ipv4String(_ host: NWEndpoint.Host) -> String? {
        switch host {
        case let .ipv4(address):
            // La descripcion trae el sufijo de interfaz ("192.168.1.5%en0").
            return "\(address)".components(separatedBy: "%").first
        case let .name(name, _):
            return name
        default:
            return nil
        }
    }

    // MARK: - Sondeo de puertos

    /// Ultimo recurso: llamar a la puerta de cada IP de la subred en el puerto 6466.
    private func probeSubnet() async {
        guard let local = Subnet.localIPv4() else { return }
        let hosts = Subnet.hosts(ipv4: local.address, prefixLength: local.prefixLength)
        guard !hosts.isEmpty else { return }

        await withTaskGroup(of: String?.self) { group in
            var running = 0
            var iterator = hosts.makeIterator()

            func addNext() {
                guard let host = iterator.next() else { return }
                running += 1
                group.addTask { await Self.isOpen(host: host) ? host : nil }
            }

            // Tope de 48 sondeos a la vez: mas satura la pila de red del telefono.
            for _ in 0..<min(48, hosts.count) { addNext() }

            while let found = await group.next() {
                running -= 1
                if Task.isCancelled { break }
                if let found {
                    merge(
                        TvDevice(
                            id: found,
                            name: found,
                            brand: .androidTv,
                            host: found,
                            discoveredVia: .portProbe
                        )
                    )
                }
                addNext()
            }
            _ = running
        }
    }

    nonisolated private static func isOpen(host: String, timeout: TimeInterval = 0.6) async -> Bool {
        await withCheckedContinuation { continuation in
            let options = NWProtocolTCP.Options()
            options.connectionTimeout = 1
            let parameters = NWParameters(tls: nil, tcp: options)
            parameters.prohibitedInterfaceTypes = [.cellular]

            let connection = NWConnection(
                host: NWEndpoint.Host(host),
                port: NWEndpoint.Port(rawValue: androidTvRemotePort)!,
                using: parameters
            )
            let once = OnceFlag()
            let finish: @Sendable (Bool) -> Void = { open in
                guard once.claim() else { return }
                connection.cancel()
                continuation.resume(returning: open)
            }

            connection.stateUpdateHandler = { state in
                switch state {
                case .ready: finish(true)
                case .failed, .cancelled: finish(false)
                case let .waiting(error):
                    // "waiting" con ECONNREFUSED es un no rotundo, no una espera.
                    if case .posix = error { finish(false) }
                default: break
                }
            }
            connection.start(queue: .global())
            DispatchQueue.global().asyncAfter(deadline: .now() + timeout) { finish(false) }
        }
    }

    // MARK: - Fusion

    /// Cuanto fiarse de cada fuente cuando dos discrepan.
    private static let sourceRank: [DiscoverySource: Int] = [
        .manual: 4, .saved: 3, .mdns: 2, .portProbe: 0,
    ]

    /// El mismo equipo aparece por mDNS y por sondeo, cada vez con datos distintos:
    /// mDNS trae nombre bonito, el sondeo solo la IP. Se fusiona por host quedandose
    /// siempre con el dato mas informativo.
    private func merge(_ incoming: TvDevice) {
        guard let index = devices.firstIndex(where: { $0.host == incoming.host }) else {
            devices.append(incoming)
            return
        }

        var existing = devices[index]
        let incomingWins =
            (Self.sourceRank[incoming.discoveredVia] ?? 0) > (Self.sourceRank[existing.discoveredVia] ?? 0)

        if incomingWins || existing.name.isEmpty || existing.name == existing.host {
            if !incoming.name.isEmpty { existing.name = incoming.name }
        }
        existing.model = existing.model ?? incoming.model
        existing.mac = existing.mac ?? incoming.mac
        if incomingWins { existing.discoveredVia = incoming.discoveredVia }
        if existing.id.isEmpty { existing.id = incoming.id }

        devices[index] = existing
    }
}

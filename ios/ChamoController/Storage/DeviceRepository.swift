import Foundation

/// TV recordada mas su credencial.
struct DeviceRecord: Codable {
    var device: TvDevice
    var credentials: TvCredentials?
}

/// Persistencia de TVs emparejadas.
///
/// Aqui solo se guarda metadato: la etiqueta que localiza la identidad y la huella
/// fijada del certificado de la TV, que es un hash publico. La clave privada vive en el
/// Keychain y nunca pasa por aqui, asi que `UserDefaults` es suficiente.
final class DeviceRepository {

    private let key = "com.chamo.controller.devices"
    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func load() -> [DeviceRecord] {
        guard let data = defaults.data(forKey: key),
              let records = try? JSONDecoder().decode([DeviceRecord].self, from: data)
        else { return [] }
        return records
    }

    func find(id: String) -> DeviceRecord? {
        load().first { $0.device.id == id }
    }

    func save(device: TvDevice, credentials: TvCredentials?) {
        var records = load()
        if let index = records.firstIndex(where: { $0.device.id == device.id }) {
            records[index] = DeviceRecord(
                device: device,
                // Guardar el dispositivo enriquecido (la MAC) no debe borrar la credencial.
                credentials: credentials ?? records[index].credentials
            )
        } else {
            records.append(DeviceRecord(device: device, credentials: credentials))
        }
        persist(records)
    }

    func forget(device: TvDevice) {
        let records = load()
        if let record = records.first(where: { $0.device.id == device.id }),
           let label = record.credentials?.keychainLabel {
            AndroidTvIdentity.delete(label: label)
        }
        persist(records.filter { $0.device.id != device.id })
    }

    private func persist(_ records: [DeviceRecord]) {
        guard let data = try? JSONEncoder().encode(records) else { return }
        defaults.set(data, forKey: key)
    }
}

/// Apps que el usuario ha puesto en su mando.
///
/// El protocolo no permite preguntarle a la TV que tiene instalado, asi que la lista
/// la arma el usuario a partir del catalogo.
final class FavoriteAppsStore {

    private let key = "com.chamo.controller.favorite-apps"
    private let defaults: UserDefaults

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
    }

    func load() -> [TvApp] {
        guard let data = defaults.data(forKey: key),
              let apps = try? JSONDecoder().decode([TvApp].self, from: data)
        else { return [] }
        return apps
    }

    func save(_ apps: [TvApp]) {
        guard let data = try? JSONEncoder().encode(apps) else { return }
        defaults.set(data, forKey: key)
    }
}

import Foundation

/// Marca / familia de protocolo de una TV. Determina que adapter la controla.
enum Brand: String, Codable {
    case androidTv
    case roku
    case samsungTizen
    case lgWebos
    case unknown
}

/// Como se encontro el dispositivo. Util para diagnosticar redes que bloquean multicast.
enum DiscoverySource: String, Codable {
    case mdns
    case portProbe
    case manual
    case saved
}

/// Una TV localizada en la red.
///
/// `id` es estable entre sesiones (MAC si se conoce, si no el host).
/// `mac` es lo unico que permite encender la TV por Wake-on-LAN, por eso se guarda
/// siempre que se pueda extraer (TXT de mDNS o CN del certificado).
struct TvDevice: Codable, Identifiable, Hashable {
    var id: String
    var name: String
    var brand: Brand
    var host: String
    var model: String?
    var mac: String?
    var discoveredVia: DiscoverySource = .manual

    var canWakeOnLan: Bool { mac != nil }
}

/// Tecla neutra de mando, independiente de marca.
enum TvKey: String, CaseIterable {
    case dpadUp, dpadDown, dpadLeft, dpadRight, dpadCenter
    case back, home, menu, info, guide
    case volumeUp, volumeDown, mute
    case channelUp, channelDown
    case mediaPlayPause, mediaPlay, mediaPause, mediaStop
    case mediaNext, mediaPrevious, mediaRewind, mediaFastForward, mediaRecord
    case power, inputSource, inputHdmi1, inputHdmi2, inputHdmi3, inputHdmi4
    case search, assistant, settings
    case num0, num1, num2, num3, num4, num5, num6, num7, num8, num9
    case colorRed, colorGreen, colorYellow, colorBlue
}

/// Lo que un adapter sabe hacer de verdad. La UI deshabilita lo que no este declarado.
enum Capability {
    case keys
    case volumeRelative
    case volumeAbsolute
    case mute
    case appLaunch
    case appList
    case textInput
    case pointer
    case powerOff
    case powerOnWol
    case currentApp
    case voice
}

/// Fallos que la UI necesita distinguir para decir algo util.
enum TvError: Error {
    case unreachable(host: String)
    case localNetworkPermissionDenied
    case authRejected
    case badPairingCode
    case disconnected(reason: String?)
    case unsupported(what: String)
    case unknown(message: String?)
}

/// Maquina de estados de la sesion con una TV.
enum ConnectionState: Equatable {
    case disconnected
    case connecting(attempt: Int)
    case needsPairing(requiresCode: Bool)
    case connected
    case failed(message: String)
}

/// Volumen reportado por la TV.
struct VolumeInfo: Equatable {
    var level: Int
    var max: Int
    var muted: Bool
}

/// Estado observable de la TV.
///
/// Ojo: el protocolo de Android TV no expone estado de reproduccion (play/pause),
/// solo app en primer plano, volumen y encendido. No inventar campos que no llegan.
struct TvState: Equatable {
    var isOn: Bool = false
    var currentApp: String?
    var volume: VolumeInfo?
}

/// App instalada en la TV, para el lanzador.
struct TvApp: Codable, Identifiable, Hashable {
    var id: String
    var name: String
}

/// Orden que la UI manda a una TV, sin saber de que marca es.
enum TvCommand {
    case key(TvKey, longPress: Bool)
    case volume(delta: Int)
    case muteToggle
    case launchApp(appId: String)
    case text(String)
    case powerOn
    case powerOff
}

/// Credencial persistente por dispositivo.
///
/// En iOS el par de claves y el certificado viven en el Keychain; aqui solo viaja la
/// etiqueta que los localiza mas la huella fijada del certificado de la TV.
struct TvCredentials: Codable, Equatable {
    var keychainLabel: String
    var serverCertificateSha256: Data?
}

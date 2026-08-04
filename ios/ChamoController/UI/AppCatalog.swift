import SwiftUI

/// Catalogo de apps de Android TV que el usuario puede anadir a su mando.
///
/// Existe porque el protocolo no permite preguntarle a la TV que tiene instalado, asi
/// que la unica alternativa seria pedirle al usuario que escriba nombres de paquete a
/// mano, que es justo lo que nadie sabe de memoria.
///
/// Ojo con los paquetes: la version para TV no es la del movil (YouTube acaba en `.tv`
/// y Netflix es `ninja`), y usar el del movil no lanza nada.
struct CatalogEntry: Identifiable {
    let id: String
    let name: String
    let color: Color
}

enum AppCatalog {

    static let entries: [CatalogEntry] = [
        CatalogEntry(id: "com.google.android.youtube.tv", name: "YouTube", color: Color(hex: 0xFF0000)),
        CatalogEntry(id: "com.netflix.ninja", name: "Netflix", color: Color(hex: 0xE50914)),
        CatalogEntry(id: "com.amazon.amazonvideo.livingroom", name: "Prime Video", color: Color(hex: 0x00A8E1)),
        CatalogEntry(id: "com.disney.disneyplus", name: "Disney+", color: Color(hex: 0x113CCF)),
        CatalogEntry(id: "com.spotify.tv.android", name: "Spotify", color: Color(hex: 0x1DB954)),
        CatalogEntry(id: "com.plexapp.android", name: "Plex", color: Color(hex: 0xE5A00D)),
        CatalogEntry(id: "tv.twitch.android.app", name: "Twitch", color: Color(hex: 0x9146FF)),
        CatalogEntry(id: "com.hbo.hbonow", name: "HBO Max", color: Color(hex: 0x991EEB)),
        CatalogEntry(id: "com.movistarplus.androidtv", name: "Movistar+", color: Color(hex: 0x019DF4)),
        CatalogEntry(id: "com.google.android.videos", name: "Google TV", color: Color(hex: 0x4285F4)),
        CatalogEntry(id: "com.google.android.play.games", name: "Play Juegos", color: Color(hex: 0x0F9D58)),
        CatalogEntry(id: "org.xbmc.kodi", name: "Kodi", color: Color(hex: 0x17B2E7)),
        CatalogEntry(id: "com.apple.atve.androidtv.appletv", name: "Apple TV", color: Color(hex: 0x333333)),
        CatalogEntry(id: "com.crunchyroll.crunchyroid", name: "Crunchyroll", color: Color(hex: 0xF47521)),
    ]

    /// Color de marca si la app esta en el catalogo; si no, uno estable a partir del id.
    static func color(of app: TvApp) -> Color {
        entries.first { $0.id == app.id }?.color ?? fallbackColor(app.id)
    }

    /// Letra del icono.
    static func initial(of app: TvApp) -> String {
        app.name.trimmingCharacters(in: .whitespaces).first.map { String($0).uppercased() } ?? "?"
    }

    /// Color derivado del identificador: siempre el mismo para la misma app, y con
    /// saturacion y luminosidad fijas para que ninguno salga ilegible.
    private static func fallbackColor(_ id: String) -> Color {
        var hash: UInt64 = 5381
        for byte in id.utf8 { hash = (hash &* 33) &+ UInt64(byte) }
        return Color(hue: Double(hash % 360) / 360, saturation: 0.55, brightness: 0.72)
    }
}

extension Color {
    init(hex: UInt32) {
        self.init(
            red: Double((hex >> 16) & 0xFF) / 255,
            green: Double((hex >> 8) & 0xFF) / 255,
            blue: Double(hex & 0xFF) / 255
        )
    }
}

import Foundation

/// Saca la MAC de donde se pueda. Sin MAC no hay Wake-on-LAN, y una TV apagada
/// no responde a nada por IP, asi que este dato vale mas de lo que parece.
///
/// En Android TV la MAC viaja en el Common Name del certificado que presenta la TV,
/// con forma `atvremote/darcy/darcy/SHIELD Android TV/XX:XX:XX:XX:XX:XX`.
enum MacExtractor {

    private static let pattern = try! NSRegularExpression(
        pattern: "\\b([0-9A-Fa-f]{2}([:-])[0-9A-Fa-f]{2}(\\2[0-9A-Fa-f]{2}){4})\\b"
    )

    /// Busca una MAC en cualquier texto (CN de certificado, TXT de mDNS).
    static func findIn(_ text: String?) -> String? {
        guard let text else { return nil }
        let range = NSRange(text.startIndex..., in: text)
        guard let match = pattern.firstMatch(in: text, range: range),
              let matched = Range(match.range, in: text) else { return nil }
        return String(text[matched]).lowercased().replacingOccurrences(of: "-", with: ":")
    }

    /// El CN viene separado por barras; el ultimo trozo suele ser la MAC.
    static func fromCertificateCommonName(_ commonName: String?) -> String? {
        guard let commonName else { return nil }
        let candidate = commonName.split(separator: "/").last.map(String.init)
        return findIn(candidate) ?? findIn(commonName)
    }
}

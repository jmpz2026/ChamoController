import Foundation
import Security

/// Identidad del cliente frente a la TV: par RSA + certificado auto-firmado.
///
/// El protocolo usa TLS mutuo sin CA: la TV no valida quien firma el certificado,
/// pero su huella queda ligada al secreto de emparejamiento, asi que el certificado
/// ES la credencial. Perderlo obliga a volver a emparejar.
///
/// En iOS la clave privada nunca sale del Keychain: se genera ahi y solo se maneja por
/// referencia. La identidad (clave + certificado) se recupera por etiqueta.
enum AndroidTvIdentity {

    private static let keySize = 2048
    private static let validityDays: TimeInterval = 3650

    /// OID 1.2.840.113549.1.1.11 — sha256WithRSAEncryption.
    private static let sha256WithRsa = Der.sequence([
        Der.objectIdentifier([1, 2, 840, 113549, 1, 1, 11]),
        Der.null(),
    ])

    /// OID 1.2.840.113549.1.1.1 — rsaEncryption.
    private static let rsaEncryption = Der.sequence([
        Der.objectIdentifier([1, 2, 840, 113549, 1, 1, 1]),
        Der.null(),
    ])

    enum Failure: Error, LocalizedError {
        case keyGeneration(String)
        case certificate(String)
        case keychain(OSStatus)

        var errorDescription: String? {
            switch self {
            case let .keyGeneration(message): return "No se pudo generar la clave: \(message)"
            case let .certificate(message): return "No se pudo crear el certificado: \(message)"
            case let .keychain(status): return "Fallo del Keychain (codigo \(status))"
            }
        }
    }

    private static func keyTag(_ label: String) -> Data {
        Data("com.chamo.controller.identity.\(label)".utf8)
    }

    /// Genera una identidad nueva y la deja guardada bajo `label`.
    static func generate(label: String, commonName: String = "ChamoController") throws -> SecIdentity {
        delete(label: label)

        let attributes: [String: Any] = [
            kSecAttrKeyType as String: kSecAttrKeyTypeRSA,
            kSecAttrKeySizeInBits as String: keySize,
            kSecPrivateKeyAttrs as String: [
                kSecAttrIsPermanent as String: true,
                kSecAttrApplicationTag as String: keyTag(label),
            ],
        ]

        var error: Unmanaged<CFError>?
        guard let privateKey = SecKeyCreateRandomKey(attributes as CFDictionary, &error) else {
            throw Failure.keyGeneration(describe(error))
        }

        let certificateDer = try selfSignedCertificate(privateKey: privateKey, commonName: commonName)
        guard let certificate = SecCertificateCreateWithData(nil, certificateDer as CFData) else {
            throw Failure.certificate("DER invalido")
        }

        let status = SecItemAdd([
            kSecClass as String: kSecClassCertificate,
            kSecValueRef as String: certificate,
            kSecAttrLabel as String: label,
        ] as CFDictionary, nil)
        guard status == errSecSuccess || status == errSecDuplicateItem else {
            throw Failure.keychain(status)
        }

        guard let identity = load(label: label) else {
            throw Failure.certificate("el Keychain no formo la identidad")
        }
        return identity
    }

    /// Recupera la identidad guardada, o nil si no hay ninguna con esa etiqueta.
    static func load(label: String) -> SecIdentity? {
        var item: CFTypeRef?
        let status = SecItemCopyMatching([
            kSecClass as String: kSecClassIdentity,
            kSecAttrLabel as String: label,
            kSecReturnRef as String: true,
        ] as CFDictionary, &item)

        guard status == errSecSuccess, let result = item else { return nil }
        // El cast directo falla en algunas versiones; hay que pasar por CFTypeRef.
        return (result as! SecIdentity)
    }

    static func delete(label: String) {
        SecItemDelete([
            kSecClass as String: kSecClassCertificate,
            kSecAttrLabel as String: label,
        ] as CFDictionary)

        SecItemDelete([
            kSecClass as String: kSecClassKey,
            kSecAttrApplicationTag as String: keyTag(label),
        ] as CFDictionary)
    }

    /// Certificado del cliente en DER.
    static func certificateDer(of identity: SecIdentity) -> Data? {
        var certificate: SecCertificate?
        guard SecIdentityCopyCertificate(identity, &certificate) == errSecSuccess,
              let certificate else { return nil }
        return SecCertificateCopyData(certificate) as Data
    }

    /// Modulo y exponente RSA de un certificado en DER, sin byte de signo.
    static func rsaComponents(certificateDer: Data) -> (modulus: Data, exponent: Data)? {
        guard let certificate = SecCertificateCreateWithData(nil, certificateDer as CFData),
              let publicKey = SecCertificateCopyKey(certificate),
              let pkcs1 = SecKeyCopyExternalRepresentation(publicKey, nil) as Data?
        else { return nil }
        return Der.rsaComponents(pkcs1PublicKey: pkcs1)
    }

    /// Common Name del certificado; de ahi sale la MAC de la TV.
    static func commonName(certificateDer: Data) -> String? {
        guard let certificate = SecCertificateCreateWithData(nil, certificateDer as CFData) else {
            return nil
        }
        return SecCertificateCopySubjectSummary(certificate) as String?
    }

    // MARK: - Certificado auto-firmado

    private static func selfSignedCertificate(privateKey: SecKey, commonName: String) throws -> Data {
        guard let publicKey = SecKeyCopyPublicKey(privateKey),
              let pkcs1 = SecKeyCopyExternalRepresentation(publicKey, nil) as Data?
        else {
            throw Failure.certificate("no se pudo exportar la clave publica")
        }

        let name = Der.sequence([
            Der.set([
                Der.sequence([
                    Der.objectIdentifier([2, 5, 4, 3]), // CN
                    Der.utf8String(commonName),
                ]),
            ]),
        ])

        let now = Date()
        let validity = Der.sequence([
            Der.utcTime(now.addingTimeInterval(-86_400)),
            Der.utcTime(now.addingTimeInterval(validityDays * 86_400)),
        ])

        var serialBytes = Data(count: 8)
        _ = serialBytes.withUnsafeMutableBytes { pointer in
            SecRandomCopyBytes(kSecRandomDefault, 8, pointer.baseAddress!)
        }

        let tbs = Der.sequence([
            Der.explicit(0, Der.integer(2)), // v3
            Der.integer(serialBytes),
            sha256WithRsa,
            name,
            validity,
            name,
            Der.sequence([rsaEncryption, Der.bitString(pkcs1)]),
        ])

        var error: Unmanaged<CFError>?
        guard let signature = SecKeyCreateSignature(
            privateKey,
            .rsaSignatureMessagePKCS1v15SHA256,
            tbs as CFData,
            &error
        ) as Data? else {
            throw Failure.certificate(describe(error))
        }

        return Der.sequence([tbs, sha256WithRsa, Der.bitString(signature)])
    }

    private static func describe(_ error: Unmanaged<CFError>?) -> String {
        guard let error else { return "motivo desconocido" }
        return (error.takeRetainedValue() as Error).localizedDescription
    }
}

import Foundation

/// Mensajes de `pairingmessage.proto` (puerto 6467), solo el subconjunto que se usa.
enum Pairing {

    enum Status: Int32 {
        case unknown = 0
        case ok = 200
        case error = 400
        case badConfiguration = 401
        case badSecret = 402
    }

    enum RoleType: Int32 {
        case unknown = 0
        case input = 1
        case output = 2
    }

    enum EncodingType: Int32 {
        case unknown = 0
        case alphanumeric = 1
        case numeric = 2
        case hexadecimal = 3
        case qrcode = 4
    }

    /// Campos de `PairingMessage` que hay que reconocer al leer.
    enum Content: Int {
        case requestAck = 11
        case option = 20
        case configurationAck = 31
        case secretAck = 41
    }

    /// Lo unico que interesa de un `PairingMessage` entrante.
    struct Incoming {
        var status: Status = .unknown
        var content: Set<Int> = []

        func has(_ content: Content) -> Bool { self.content.contains(content.rawValue) }
    }

    private static let protocolVersion: Int32 = 2

    /// Cabecera comun: version de protocolo y STATUS_OK.
    private static func envelope(_ body: (inout ProtoWriter) -> Void) -> Data {
        ProtoWriter.encode { writer in
            writer.int32(1, protocolVersion)
            writer.enumValue(2, Status.ok.rawValue)
            body(&writer)
        }
    }

    private static func hexEncoding(_ writer: inout ProtoWriter) {
        writer.enumValue(1, EncodingType.hexadecimal.rawValue)
        writer.uint32(2, UInt32(pairingCodeLength))
    }

    static func request(clientName: String, serviceName: String) -> Data {
        envelope { writer in
            writer.message(10) { request in
                request.string(1, serviceName)
                request.string(2, clientName)
            }
        }
    }

    static func option() -> Data {
        envelope { writer in
            writer.message(20) { option in
                option.message(1, hexEncoding)
                option.enumValue(3, RoleType.input.rawValue)
            }
        }
    }

    static func configuration() -> Data {
        envelope { writer in
            writer.message(30) { configuration in
                configuration.message(1, hexEncoding)
                configuration.enumValue(2, RoleType.input.rawValue)
            }
        }
    }

    static func secret(_ secret: Data) -> Data {
        envelope { writer in
            writer.message(40) { message in
                message.bytes(1, secret)
            }
        }
    }

    static func decode(_ data: Data) throws -> Incoming {
        var reader = ProtoReader(data)
        var message = Incoming()
        while let field = try reader.nextField() {
            switch field.number {
            case 2:
                message.status = Status(rawValue: try reader.readInt32()) ?? .unknown
            case 10, 11, 20, 30, 31, 40, 41:
                _ = try reader.readData()
                message.content.insert(field.number)
            default:
                try reader.skip(field)
            }
        }
        return message
    }
}

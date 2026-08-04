import Foundation

/// Codigos de tecla del protocolo, espejo de `android.view.KeyEvent`.
/// Solo estan los que el mando llega a mandar.
enum RemoteKeyCode: Int32 {
    case home = 3
    case back = 4
    case num0 = 7, num1 = 8, num2 = 9, num3 = 10, num4 = 11
    case num5 = 12, num6 = 13, num7 = 14, num8 = 15, num9 = 16
    case dpadUp = 19, dpadDown = 20, dpadLeft = 21, dpadRight = 22, dpadCenter = 23
    case volumeUp = 24, volumeDown = 25
    case power = 26
    case menu = 82
    case search = 84
    case mediaPlayPause = 85, mediaStop = 86, mediaNext = 87, mediaPrevious = 88
    case mediaRewind = 89, mediaFastForward = 90
    case mediaPlay = 126, mediaPause = 127, mediaRecord = 130
    case volumeMute = 164
    case info = 165
    case channelUp = 166, channelDown = 167
    case guide = 172
    case settings = 176
    case tvInput = 178
    case progRed = 183, progGreen = 184, progYellow = 185, progBlue = 186
    case assist = 219
    case tvInputHdmi1 = 243, tvInputHdmi2 = 244, tvInputHdmi3 = 245, tvInputHdmi4 = 246
}

enum RemoteDirection: Int32 {
    case unknown = 0
    case startLong = 1
    case endLong = 2
    case short = 3
}

/// Mensajes de `remotemessage.proto` (puerto 6466).
enum Remote {

    /// Datos que la app publica de si misma en el handshake.
    struct DeviceInfo {
        var model: String
        var vendor: String
        var packageName: String
        var appVersion: String
    }

    /// Lo que llega de la TV, ya interpretado.
    enum Incoming {
        case configure
        case setActive
        case ping(val1: Int32)
        case started(Bool)
        case volume(VolumeInfo)
        case imeCounters(imeCounter: Int32, fieldCounter: Int32)
        case currentApp(packageName: String, imeCounter: Int32, fieldCounter: Int32)
        case error
        case other
    }

    static func configure(deviceInfo: DeviceInfo) -> Data {
        ProtoWriter.encode { writer in
            writer.message(1) { configure in
                configure.int32(1, remoteMagic)
                configure.message(2) { info in
                    info.string(1, deviceInfo.model)
                    info.string(2, deviceInfo.vendor)
                    info.int32(3, 1)
                    info.string(4, "1")
                    info.string(5, deviceInfo.packageName)
                    info.string(6, deviceInfo.appVersion)
                }
            }
        }
    }

    static func setActive() -> Data {
        ProtoWriter.encode { writer in
            writer.message(2) { active in
                active.int32(1, remoteMagic)
            }
        }
    }

    static func pingResponse(val1: Int32) -> Data {
        ProtoWriter.encode { writer in
            writer.message(9) { response in
                response.int32(1, val1)
            }
        }
    }

    static func keyInject(_ key: RemoteKeyCode, direction: RemoteDirection) -> Data {
        ProtoWriter.encode { writer in
            writer.message(10) { inject in
                inject.enumValue(1, key.rawValue)
                inject.enumValue(2, direction.rawValue)
            }
        }
    }

    /// Texto al campo activo. Los contadores no se inventan: son los que publica la TV.
    static func imeBatchEdit(text: String, imeCounter: Int32, fieldCounter: Int32) -> Data {
        let caret = Int32(max(text.count - 1, 0))
        return ProtoWriter.encode { writer in
            writer.message(21) { edit in
                edit.int32(1, imeCounter)
                edit.int32(2, fieldCounter)
                edit.message(3) { info in
                    info.int32(1, 1)
                    info.message(2) { field in
                        field.int32(1, caret)
                        field.int32(2, caret)
                        field.string(3, text)
                    }
                }
            }
        }
    }

    static func appLinkLaunch(_ appLink: String) -> Data {
        ProtoWriter.encode { writer in
            writer.message(90) { request in
                request.string(1, appLink)
            }
        }
    }

    static func decode(_ data: Data) throws -> Incoming {
        var reader = ProtoReader(data)
        var result: Incoming = .other

        while let field = try reader.nextField() {
            guard field.wireType == 2 else {
                try reader.skip(field)
                continue
            }
            let payload = try reader.readData()

            switch field.number {
            case 1: result = .configure
            case 2: result = .setActive
            case 3: result = .error
            case 8: result = .ping(val1: try decodeInt32(payload, field: 1))
            case 20: result = try decodeImeKeyInject(payload)
            case 21: result = try decodeBatchEdit(payload)
            case 40: result = .started(try decodeBool(payload, field: 1))
            case 50: result = .volume(try decodeVolume(payload))
            default: continue
            }
        }
        return result
    }

    // MARK: - Submensajes

    private static func decodeInt32(_ data: Data, field number: Int) throws -> Int32 {
        var reader = ProtoReader(data)
        while let field = try reader.nextField() {
            if field.number == number, field.wireType == 0 { return try reader.readInt32() }
            try reader.skip(field)
        }
        return 0
    }

    private static func decodeBool(_ data: Data, field number: Int) throws -> Bool {
        var reader = ProtoReader(data)
        while let field = try reader.nextField() {
            if field.number == number, field.wireType == 0 { return try reader.readBool() }
            try reader.skip(field)
        }
        return false
    }

    private static func decodeVolume(_ data: Data) throws -> VolumeInfo {
        var reader = ProtoReader(data)
        var maximum: UInt32 = 0
        var level: UInt32 = 0
        var muted = false

        while let field = try reader.nextField() {
            switch (field.number, field.wireType) {
            case (6, 0): maximum = try reader.readUInt32()
            case (7, 0): level = try reader.readUInt32()
            case (8, 0): muted = try reader.readBool()
            default: try reader.skip(field)
            }
        }
        return VolumeInfo(level: Int(level), max: Int(maximum), muted: muted)
    }

    private static func decodeBatchEdit(_ data: Data) throws -> Incoming {
        var reader = ProtoReader(data)
        var imeCounter: Int32 = 0
        var fieldCounter: Int32 = 0

        while let field = try reader.nextField() {
            switch (field.number, field.wireType) {
            case (1, 0): imeCounter = try reader.readInt32()
            case (2, 0): fieldCounter = try reader.readInt32()
            default: try reader.skip(field)
            }
        }
        return .imeCounters(imeCounter: imeCounter, fieldCounter: fieldCounter)
    }

    /// `RemoteImeKeyInject` trae la app en primer plano y, de paso, los contadores de IME.
    private static func decodeImeKeyInject(_ data: Data) throws -> Incoming {
        var reader = ProtoReader(data)
        var packageName = ""
        var imeCounter: Int32 = 0
        var fieldCounter: Int32 = 0

        while let field = try reader.nextField() {
            guard field.wireType == 2 else {
                try reader.skip(field)
                continue
            }
            let payload = try reader.readData()
            switch field.number {
            case 1:
                var appInfo = ProtoReader(payload)
                while let inner = try appInfo.nextField() {
                    switch (inner.number, inner.wireType) {
                    case (1, 0): imeCounter = try appInfo.readInt32()
                    case (12, 2): packageName = try appInfo.readString()
                    default: try appInfo.skip(inner)
                    }
                }
            case 2:
                fieldCounter = try decodeInt32(payload, field: 1)
            default:
                continue
            }
        }
        return .currentApp(
            packageName: packageName,
            imeCounter: imeCounter,
            fieldCounter: fieldCounter
        )
    }
}

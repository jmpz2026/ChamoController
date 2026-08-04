import Foundation

/// Codificacion protobuf minima, escrita a mano.
///
/// El protocolo usa una docena de mensajes contados, asi que sale mas barato esto que
/// arrastrar SwiftProtobuf y su generacion de codigo con `protoc`. Semantica proto3:
/// los escalares con valor por defecto no se serializan, los campos de mensaje si,
/// porque en proto3 un submensaje presente y vacio no es lo mismo que ausente.
struct ProtoWriter {

    private(set) var data = Data()

    private enum WireType: UInt64 {
        case varint = 0
        case lengthDelimited = 2
    }

    private mutating func tag(_ field: Int, _ wire: WireType) {
        varint(UInt64(field) << 3 | wire.rawValue)
    }

    mutating func varint(_ value: UInt64) {
        var remaining = value
        while true {
            if remaining & ~0x7F == 0 {
                data.append(UInt8(remaining))
                return
            }
            data.append(UInt8(remaining & 0x7F | 0x80))
            remaining >>= 7
        }
    }

    /// Los negativos van en complemento a dos de 64 bits, como hace protobuf con int32.
    mutating func int32(_ field: Int, _ value: Int32) {
        guard value != 0 else { return }
        tag(field, .varint)
        varint(UInt64(bitPattern: Int64(value)))
    }

    mutating func uint32(_ field: Int, _ value: UInt32) {
        guard value != 0 else { return }
        tag(field, .varint)
        varint(UInt64(value))
    }

    mutating func bool(_ field: Int, _ value: Bool) {
        guard value else { return }
        tag(field, .varint)
        varint(1)
    }

    /// Los enum de proto3 son varint; el valor 0 se omite igual que cualquier escalar.
    mutating func enumValue(_ field: Int, _ value: Int32) {
        int32(field, value)
    }

    mutating func string(_ field: Int, _ value: String) {
        guard !value.isEmpty else { return }
        bytes(field, Data(value.utf8))
    }

    mutating func bytes(_ field: Int, _ value: Data) {
        guard !value.isEmpty else { return }
        tag(field, .lengthDelimited)
        varint(UInt64(value.count))
        data.append(value)
    }

    /// Submensaje. Se emite siempre, incluso vacio: su presencia es informacion.
    mutating func message(_ field: Int, _ body: (inout ProtoWriter) -> Void) {
        var nested = ProtoWriter()
        body(&nested)
        tag(field, .lengthDelimited)
        varint(UInt64(nested.data.count))
        data.append(nested.data)
    }

    static func encode(_ body: (inout ProtoWriter) -> Void) -> Data {
        var writer = ProtoWriter()
        body(&writer)
        return writer.data
    }
}

/// Lectura protobuf minima: recorre campos y deja saltar lo que no interesa.
struct ProtoReader {

    enum Failure: Error {
        case malformed(String)
    }

    private let bytes: [UInt8]
    private var index = 0

    init(_ data: Data) {
        self.bytes = [UInt8](data)
    }

    var isAtEnd: Bool { index >= bytes.count }

    struct Field {
        let number: Int
        let wireType: UInt64
    }

    mutating func nextField() throws -> Field? {
        guard !isAtEnd else { return nil }
        let key = try readVarint()
        return Field(number: Int(key >> 3), wireType: key & 0x7)
    }

    mutating func readVarint() throws -> UInt64 {
        var result: UInt64 = 0
        var shift: UInt64 = 0
        while shift < 64 {
            guard index < bytes.count else { throw Failure.malformed("varint truncado") }
            let byte = bytes[index]
            index += 1
            result |= UInt64(byte & 0x7F) << shift
            if byte & 0x80 == 0 { return result }
            shift += 7
        }
        throw Failure.malformed("varint demasiado largo")
    }

    mutating func readInt32() throws -> Int32 {
        Int32(truncatingIfNeeded: Int64(bitPattern: try readVarint()))
    }

    mutating func readUInt32() throws -> UInt32 {
        UInt32(truncatingIfNeeded: try readVarint())
    }

    mutating func readBool() throws -> Bool {
        try readVarint() != 0
    }

    mutating func readData() throws -> Data {
        let length = Int(try readVarint())
        guard length >= 0, index + length <= bytes.count else {
            throw Failure.malformed("longitud fuera de rango")
        }
        let slice = Data(bytes[index..<(index + length)])
        index += length
        return slice
    }

    mutating func readString() throws -> String {
        String(decoding: try readData(), as: UTF8.self)
    }

    /// Descarta un campo que no se entiende, para no romper con TVs mas nuevas.
    mutating func skip(_ field: Field) throws {
        switch field.wireType {
        case 0: _ = try readVarint()
        case 1: index += 8
        case 2: _ = try readData()
        case 5: index += 4
        default: throw Failure.malformed("wire type desconocido: \(field.wireType)")
        }
        guard index <= bytes.count else { throw Failure.malformed("mensaje truncado") }
    }
}

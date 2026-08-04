import XCTest
@testable import ChamoController

/// Tests de la logica pura: codificacion, parseo y calculo.
/// Lo que toca red, Keychain o TLS no esta aqui; eso solo se prueba contra una TV real.
final class ProtoWireTests: XCTestCase {

    func testVarintUsaElMinimoDeBytes() {
        XCTAssertEqual(ProtoWriter.encode { $0.varint(0) }, Data([0x00]))
        XCTAssertEqual(ProtoWriter.encode { $0.varint(127) }, Data([0x7F]))
        XCTAssertEqual(ProtoWriter.encode { $0.varint(128) }, Data([0x80, 0x01]))
        XCTAssertEqual(ProtoWriter.encode { $0.varint(300) }, Data([0xAC, 0x02]))
    }

    func testEscalaresPorDefectoNoSeSerializan() {
        let data = ProtoWriter.encode { writer in
            writer.int32(1, 0)
            writer.string(2, "")
            writer.bool(3, false)
        }
        XCTAssertTrue(data.isEmpty)
    }

    func testSubmensajeVacioSiSeEmite() {
        // En proto3 un submensaje presente y vacio no es lo mismo que ausente: la TV
        // distingue PairingConfigurationAck por su mera presencia.
        let data = ProtoWriter.encode { writer in
            writer.message(31) { _ in }
        }
        XCTAssertEqual(data, Data([0xFA, 0x01, 0x00]))
    }

    func testIdaYVueltaDeUnMensajeDeTecla() throws {
        let encoded = Remote.keyInject(.dpadUp, direction: .short)
        var reader = ProtoReader(encoded)

        let field = try XCTUnwrap(try reader.nextField())
        XCTAssertEqual(field.number, 10)

        var inject = ProtoReader(try reader.readData())
        let keyField = try XCTUnwrap(try inject.nextField())
        XCTAssertEqual(keyField.number, 1)
        XCTAssertEqual(try inject.readInt32(), RemoteKeyCode.dpadUp.rawValue)
    }

    func testDecodeReconoceElPing() throws {
        let ping = ProtoWriter.encode { writer in
            writer.message(8) { request in
                request.int32(1, 42)
                request.int32(2, 7)
            }
        }
        guard case let .ping(val1) = try Remote.decode(ping) else {
            return XCTFail("se esperaba un ping")
        }
        XCTAssertEqual(val1, 42)
    }

    func testDecodeLeeElVolumen() throws {
        let message = ProtoWriter.encode { writer in
            writer.message(50) { volume in
                volume.uint32(6, 100)
                volume.uint32(7, 35)
                volume.bool(8, true)
            }
        }
        guard case let .volume(info) = try Remote.decode(message) else {
            return XCTFail("se esperaba volumen")
        }
        XCTAssertEqual(info, VolumeInfo(level: 35, max: 100, muted: true))
    }

    func testDecodeIgnoraCamposDesconocidos() throws {
        // Una TV mas nueva puede meter campos que esta app no conoce; no deben romper.
        let message = ProtoWriter.encode { writer in
            writer.int32(77, 5)
            writer.message(40) { start in start.bool(1, true) }
        }
        guard case let .started(isOn) = try Remote.decode(message) else {
            return XCTFail("se esperaba started")
        }
        XCTAssertTrue(isOn)
    }

    func testPairingDecodeSacaEstadoYContenido() throws {
        let raw = ProtoWriter.encode { writer in
            writer.int32(1, 2)
            writer.enumValue(2, Pairing.Status.ok.rawValue)
            writer.message(11) { ack in ack.string(1, "TV del salon") }
        }
        let message = try Pairing.decode(raw)
        XCTAssertEqual(message.status, .ok)
        XCTAssertTrue(message.has(.requestAck))
        XCTAssertFalse(message.has(.secretAck))
    }
}

final class PairingSecretTests: XCTestCase {

    func testCodigoDeSeisHexadecimalesDaTresBytes() throws {
        XCTAssertEqual(try PairingSecret.parseCode("A1B2C3"), Data([0xA1, 0xB2, 0xC3]))
    }

    func testCodigoConLongitudDistintaFalla() {
        XCTAssertThrowsError(try PairingSecret.parseCode("A1B2"))
    }

    func testCodigoNoHexadecimalFalla() {
        XCTAssertThrowsError(try PairingSecret.parseCode("ZZZZZZ"))
    }
}

final class DerTests: XCTestCase {

    func testLongitudCortaYLarga() {
        XCTAssertEqual(Der.length(10), Data([0x0A]))
        XCTAssertEqual(Der.length(200), Data([0x81, 0xC8]))
        XCTAssertEqual(Der.length(300), Data([0x82, 0x01, 0x2C]))
    }

    func testIntegerAnadeByteDeSignoCuandoHaceFalta() {
        XCTAssertEqual(Der.integer(Data([0x80])), Data([0x02, 0x02, 0x00, 0x80]))
        XCTAssertEqual(Der.integer(Data([0x7F])), Data([0x02, 0x01, 0x7F]))
    }

    func testOidRsaEncryption() {
        XCTAssertEqual(
            Der.objectIdentifier([1, 2, 840, 113549, 1, 1, 1]),
            Data([0x06, 0x09, 0x2A, 0x86, 0x48, 0x86, 0xF7, 0x0D, 0x01, 0x01, 0x01])
        )
    }

    func testComponentesRsaSinByteDeSigno() throws {
        // SEQUENCE { INTEGER 0x00FF, INTEGER 0x010001 }
        let pkcs1 = Der.sequence([
            Der.integer(Data([0xFF])),
            Der.integer(Data([0x01, 0x00, 0x01])),
        ])
        let components = try XCTUnwrap(Der.rsaComponents(pkcs1PublicKey: pkcs1))
        XCTAssertEqual(components.modulus, Data([0xFF]))
        XCTAssertEqual(components.exponent, Data([0x01, 0x00, 0x01]))
    }
}

final class UtilityTests: XCTestCase {

    func testMacDesdeElCommonNameDelCertificado() {
        XCTAssertEqual(
            MacExtractor.fromCertificateCommonName("atvremote/darcy/darcy/SHIELD/A1:B2:C3:D4:E5:F6"),
            "a1:b2:c3:d4:e5:f6"
        )
    }

    func testMacConGuionesSeNormaliza() {
        XCTAssertEqual(MacExtractor.findIn("bt=A1-B2-C3-D4-E5-F6"), "a1:b2:c3:d4:e5:f6")
    }

    func testWakeOnLanParseaLaMac() throws {
        XCTAssertEqual(try WakeOnLan.parseMac("a1:b2:c3:d4:e5:f6"), [0xA1, 0xB2, 0xC3, 0xD4, 0xE5, 0xF6])
        XCTAssertThrowsError(try WakeOnLan.parseMac("a1:b2:c3"))
    }

    func testSubredExcluyeRedBroadcastYPropia() {
        let hosts = Subnet.hosts(ipv4: "192.168.1.10", prefixLength: 24)
        XCTAssertEqual(hosts.count, 253)
        XCTAssertFalse(hosts.contains("192.168.1.0"))
        XCTAssertFalse(hosts.contains("192.168.1.255"))
        XCTAssertFalse(hosts.contains("192.168.1.10"))
    }

    func testSubredDemasiadoGrandeNoSeEnumera() {
        XCTAssertTrue(Subnet.hosts(ipv4: "10.0.0.5", prefixLength: 16).isEmpty)
    }

    func testAppLinkEnvuelveElPaquete() {
        XCTAssertEqual(
            AndroidTvController.appLink(for: "com.netflix.ninja"),
            "market://launch?id=com.netflix.ninja"
        )
    }

    func testAppLinkRespetaUnDeepLink() {
        XCTAssertEqual(
            AndroidTvController.appLink(for: "https://www.youtube.com/tv"),
            "https://www.youtube.com/tv"
        )
    }

    func testBackoffCreceYTapa() {
        let backoff = Backoff(initialMillis: 100, maxMillis: 1000, factor: 2, jitter: 0)
        XCTAssertEqual(backoff.nextDelayMillis(), 100)
        XCTAssertEqual(backoff.nextDelayMillis(), 200)
        XCTAssertEqual(backoff.nextDelayMillis(), 400)
        XCTAssertEqual(backoff.nextDelayMillis(), 800)
        XCTAssertEqual(backoff.nextDelayMillis(), 1000)
        backoff.reset()
        XCTAssertEqual(backoff.nextDelayMillis(), 100)
    }
}

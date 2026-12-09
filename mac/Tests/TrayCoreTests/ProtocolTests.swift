import Foundation
@testable import TrayCore
import XCTest

struct TestVector {
    let key: Data
    let pairingId: Data
    let serverNonce: Data
    let clientNonce: Data
    let requestIV: Data
    let headerJSON: String
    let headerLength: Int
    let payload: Data
    let c2sKey: Data
    let s2cKey: Data
    let plaintext: Data
    let prefix68: Data
    let ctLen: Int
    let requestCiphertext: Data
    let responseIV: Data
    let responsePlaintext: String
    let responseCiphertext: Data

    static func load() throws -> TestVector {
        let root = URL(fileURLWithPath: #filePath)
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
            .deletingLastPathComponent()
        let url = root.appendingPathComponent("protocol/test-vector.json")
        let data = try Data(contentsOf: url)
        guard let object = try JSONSerialization.jsonObject(with: data) as? [String: Any],
              let inputs = object["inputs"] as? [String: Any],
              let derived = object["derivedKeys"] as? [String: Any],
              let request = object["request"] as? [String: Any],
              let response = object["response"] as? [String: Any],
              let key = (inputs["K"] as? String).flatMap(Data.init(hex:)),
              let pairingId = (inputs["pairingId"] as? String).flatMap(Data.init(hex:)),
              let serverNonce = (inputs["serverNonce"] as? String).flatMap(Data.init(hex:)),
              let clientNonce = (inputs["clientNonce"] as? String).flatMap(Data.init(hex:)),
              let requestIV = (inputs["requestIv"] as? String).flatMap(Data.init(hex:)),
              let headerJSON = inputs["headerJson"] as? String,
              let headerLength = inputs["headerLength"] as? Int,
              let payload = (inputs["payloadUtf8"] as? String).map({ Data($0.utf8) }),
              let c2sKey = (derived["c2sKey"] as? String).flatMap(Data.init(hex:)),
              let s2cKey = (derived["s2cKey"] as? String).flatMap(Data.init(hex:)),
              let plaintext = (request["plaintext"] as? String).flatMap(Data.init(hex:)),
              let prefix = (request["prefix68"] as? String).flatMap(Data.init(hex:)),
              let ctLen = request["ctLen"] as? Int,
              let requestCiphertext = (request["ciphertextAndTag"] as? String).flatMap(Data.init(hex:)),
              let responseIV = (response["iv"] as? String).flatMap(Data.init(hex:)),
              let responsePlaintext = response["plaintextUtf8"] as? String,
              let responseCiphertext = (response["ciphertextAndTag"] as? String).flatMap(Data.init(hex:))
        else {
            throw NSError(domain: "TestVector", code: 1)
        }
        return TestVector(
            key: key,
            pairingId: pairingId,
            serverNonce: serverNonce,
            clientNonce: clientNonce,
            requestIV: requestIV,
            headerJSON: headerJSON,
            headerLength: headerLength,
            payload: payload,
            c2sKey: c2sKey,
            s2cKey: s2cKey,
            plaintext: plaintext,
            prefix68: prefix,
            ctLen: ctLen,
            requestCiphertext: requestCiphertext,
            responseIV: responseIV,
            responsePlaintext: responsePlaintext,
            responseCiphertext: responseCiphertext
        )
    }
}

final class ProtocolVectorTests: XCTestCase {
    func testKeyDerivationMatchesVector() throws {
        let vector = try TestVector.load()
        XCTAssertEqual(
            TrayCrypto.clientToServerKey(
                pairingKey: vector.key,
                serverNonce: vector.serverNonce,
                clientNonce: vector.clientNonce
            ).hexString,
            vector.c2sKey.hexString
        )
        XCTAssertEqual(
            TrayCrypto.serverToClientKey(
                pairingKey: vector.key,
                serverNonce: vector.serverNonce,
                clientNonce: vector.clientNonce
            ).hexString,
            vector.s2cKey.hexString
        )
    }

    func testRequestEncodingMatchesVectorByteForByte() throws {
        let vector = try TestVector.load()
        let header = ItemHeader(kind: .text, mime: "text/plain", length: 5)
        XCTAssertEqual(String(data: header.encoded(), encoding: .utf8), vector.headerJSON)
        XCTAssertEqual(header.encoded().count, vector.headerLength)

        let sealed = try RequestWire.seal(
            header: header,
            payload: vector.payload,
            pairingId: vector.pairingId,
            clientNonce: vector.clientNonce,
            iv: vector.requestIV,
            serverNonce: vector.serverNonce,
            key: vector.c2sKey
        )
        XCTAssertEqual(sealed.prefix.hexString, vector.prefix68.hexString)
        XCTAssertEqual(sealed.ciphertextAndTag.count, vector.ctLen)
        XCTAssertEqual(sealed.ciphertextAndTag.hexString, vector.requestCiphertext.hexString)
        XCTAssertEqual(
            Bytes.be32(vector.headerLength) + header.encoded() + vector.payload,
            vector.plaintext
        )
    }

    func testRequestOpensFromVector() throws {
        let vector = try TestVector.load()
        let opened = try RequestWire.open(
            prefixData: vector.prefix68,
            ciphertextAndTag: vector.requestCiphertext,
            serverNonce: vector.serverNonce,
            key: vector.c2sKey
        )
        XCTAssertEqual(opened.header, ItemHeader(kind: .text, mime: "text/plain", length: 5))
        XCTAssertEqual(opened.payload, vector.payload)
        XCTAssertEqual(opened.prefix.pairingId, vector.pairingId)
        XCTAssertEqual(opened.prefix.clientNonce, vector.clientNonce)
    }

    func testResponseSealingAndOpeningMatchVector() throws {
        let vector = try TestVector.load()
        let frame = try ResponseWire.seal(
            .ok,
            key: vector.s2cKey,
            serverNonce: vector.serverNonce,
            clientNonce: vector.clientNonce,
            iv: vector.responseIV
        )
        XCTAssertEqual(frame.slice(16, frame.count).hexString, vector.responseCiphertext.hexString)
        XCTAssertEqual(Bytes.readBE32(frame, at: 0), vector.responseCiphertext.count)
        XCTAssertEqual(frame.slice(4, 16), vector.responseIV)

        let opened = try ResponseWire.open(
            frame,
            key: vector.s2cKey,
            serverNonce: vector.serverNonce,
            clientNonce: vector.clientNonce
        )
        XCTAssertEqual(opened, .ok)
        XCTAssertEqual(String(data: opened.encoded, encoding: .utf8), vector.responsePlaintext)
    }

    func testGreetingIsThirtySixBytes() {
        let nonce = Bytes.random(32)
        let greeting = Greeting(serverNonce: nonce)
        XCTAssertEqual(greeting.encoded().count, 36)
        XCTAssertEqual(try? Greeting.parse(greeting.encoded()).serverNonce, nonce)
    }
}

final class HeaderTests: XCTestCase {
    func testTextHeaderExactEncoding() {
        let header = ItemHeader(kind: .text, mime: "text/plain", length: 5)
        XCTAssertEqual(
            String(data: header.encoded(), encoding: .utf8),
            "{\"type\":\"text\",\"mime\":\"text/plain\",\"length\":5}"
        )
    }

    func testImageHeaderRoundTrip() throws {
        let header = ItemHeader(kind: .image, mime: "image/png", length: 128)
        XCTAssertEqual(try ItemHeader.parse(header.encoded()), header)
    }

    func testPairHeaderRoundTrip() throws {
        let header = ItemHeader(kind: .pair, mime: "text/plain", length: 12)
        XCTAssertEqual(try ItemHeader.parse(header.encoded()), header)
    }

    func testRejectsHeaderOverFourKiB() {
        let data = Data(repeating: 0x20, count: 4097)
        XCTAssertThrowsError(try ItemHeader.parse(data))
    }

    func testRejectsUnknownType() {
        let data = Data("{\"type\":\"video\",\"mime\":\"video/mp4\",\"length\":0}".utf8)
        XCTAssertThrowsError(try ItemHeader.parse(data)) { error in
            XCTAssertEqual(error as? TrayWireError, .unsupportedType)
        }
    }

    func testRejectsExtraAndMissingKeys() {
        XCTAssertThrowsError(try ItemHeader.parse(
            Data("{\"type\":\"text\",\"mime\":\"text/plain\",\"length\":0,\"x\":1}".utf8)
        ))
        XCTAssertThrowsError(try ItemHeader.parse(
            Data("{\"type\":\"text\",\"mime\":\"text/plain\"}".utf8)
        ))
    }

    func testLengthMismatchIsInvalidPayload() {
        let header = ItemHeader(kind: .text, mime: "text/plain", length: 4)
        XCTAssertEqual(header.validationCode(payloadCount: 5), "invalid_payload")
    }

    func testUnknownImageMIMEIsUnsupportedType() {
        let header = ItemHeader(kind: .image, mime: "image/gif", length: 1)
        XCTAssertEqual(header.validationCode(payloadCount: 1), "unsupported_type")
    }

    func testOversizedTextIsInvalidPayload() {
        let header = ItemHeader(kind: .text, mime: "text/plain", length: Limits.maxTextBytes + 1)
        XCTAssertEqual(
            header.validationCode(payloadCount: Limits.maxTextBytes + 1),
            "invalid_payload"
        )
    }

    func testPairLabelLimit() {
        let header = ItemHeader(
            kind: .pair,
            mime: "text/plain",
            length: Limits.maxPairLabelBytes + 1
        )
        XCTAssertEqual(
            header.validationCode(payloadCount: Limits.maxPairLabelBytes + 1),
            "invalid_payload"
        )
    }
}

final class CryptoRejectionTests: XCTestCase {
    func testFlippedCiphertextByteIsRejected() throws {
        let vector = try TestVector.load()
        var ciphertext = vector.requestCiphertext
        ciphertext[ciphertext.count - 1] ^= 0xff
        XCTAssertThrowsError(try RequestWire.open(
            prefixData: vector.prefix68,
            ciphertextAndTag: ciphertext,
            serverNonce: vector.serverNonce,
            key: vector.c2sKey
        ))
    }

    func testFlippedHeaderByteIsRejected() throws {
        let vector = try TestVector.load()
        var ciphertext = vector.requestCiphertext
        ciphertext[0] ^= 0x01
        XCTAssertThrowsError(try RequestWire.open(
            prefixData: vector.prefix68,
            ciphertextAndTag: ciphertext,
            serverNonce: vector.serverNonce,
            key: vector.c2sKey
        )) { error in
            XCTAssertEqual(error as? TrayWireError, .authenticationFailed)
        }
    }

    func testWrongKeyIsRejected() throws {
        let vector = try TestVector.load()
        let wrong = Data(repeating: 0x42, count: 32)
        XCTAssertThrowsError(try RequestWire.open(
            prefixData: vector.prefix68,
            ciphertextAndTag: vector.requestCiphertext,
            serverNonce: vector.serverNonce,
            key: wrong
        ))
    }

    func testOversizedCtLenIsRejectedBeforeReading() throws {
        var prefix = Data("CLP1".utf8)
        prefix += Data(repeating: 0x40, count: 16)
        prefix += Data(repeating: 0xb2, count: 32)
        prefix += Data(repeating: 0xc3, count: 12)
        prefix += Bytes.be32(Limits.maxRequestCiphertext + 1)
        XCTAssertEqual(prefix.count, 68)
        XCTAssertThrowsError(try RequestPrefix.parse(prefix)) { error in
            XCTAssertEqual(error as? TrayWireError, .oversizedCiphertext)
        }
    }
}

final class PairingURITests: XCTestCase {
    func testRoundTrip() {
        let uri = PairingURI(
            macId: Bytes.random(16),
            pairingId: Bytes.random(16),
            key: Bytes.random(32)
        )
        XCTAssertEqual(PairingURI(parsing: uri.string), uri)
        XCTAssertFalse(uri.key.base64URLString.contains("="))
        XCTAssertFalse(uri.pairingId.base64URLString.contains("="))
        XCTAssertFalse(uri.macId.base64URLString.contains("="))
    }

    func testRejectsBadVersion() {
        let uri = PairingURI(
            macId: Bytes.random(16),
            pairingId: Bytes.random(16),
            key: Bytes.random(32)
        ).string.replacingOccurrences(of: "v=1", with: "v=2")
        XCTAssertNil(PairingURI(parsing: uri))
    }

    func testRejectsWrongLengths() {
        let string = "tray://pair?v=1&mac=AAAA&pid=AAAA&k=AAAA"
        XCTAssertNil(PairingURI(parsing: string))
    }

    func testRejectsDeepLinkOutsideScannerShape() {
        XCTAssertNil(PairingURI(parsing: "https://pair?v=1"))
        XCTAssertNil(PairingURI(parsing: "tray://other?v=1"))
    }
}

final class TXTRecordTests: XCTestCase {
    func testRoundTrip() {
        let encoded = TXTRecord.encode([("v", "1"), ("id", "AAECAwQFBgcICQoLDA0ODw")])
        XCTAssertEqual(
            TXTRecord.decode(encoded),
            ["v": "1", "id": "AAECAwQFBgcICQoLDA0ODw"]
        )
    }
}

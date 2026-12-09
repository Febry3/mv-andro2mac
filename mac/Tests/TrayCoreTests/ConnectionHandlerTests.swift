import Foundation
@testable import TrayCore
import XCTest

final class FakeChannel: ByteChannel {
    var input: Data
    var output = Data()
    var closed = false
    var readCounts: [Int] = []

    init(input: Data) {
        self.input = input
    }

    func readExactly(_ count: Int) throws -> Data {
        readCounts.append(count)
        guard input.count >= count else { throw TrayWireError.truncated }
        let value = Data(input.prefix(count))
        input.removeFirst(count)
        return value
    }

    func write(_ data: Data) throws {
        output.append(data)
    }

    func close() {
        closed = true
    }
}

final class FakeSink: ClipboardSink {
    var items: [ReceivedItem] = []
    var error: ClipboardError?

    func write(_ item: ReceivedItem) throws {
        if let error { throw error }
        items.append(item)
    }
}

final class NonceBox {
    var used = false
}

final class Harness {
    let key: Data
    let pairingId: Data
    let serverNonce: Data
    let clientNonce = Bytes.random(32)
    let requestIV = Bytes.random(12)
    let store: InMemoryPairingStore
    let offers = PairingOfferStore()
    let sink = FakeSink()
    let handler: ConnectionHandler
    let now: Date

    init(
        stored: Bool = true,
        now: Date = Date(),
        serverNonce: Data = Bytes.random(32)
    ) {
        key = Bytes.random(32)
        pairingId = Bytes.random(16)
        self.serverNonce = serverNonce
        self.now = now
        store = InMemoryPairingStore(
            pairing: stored ? StoredPairing(key: key, pairingId: pairingId) : nil
        )
        let box = NonceBox()
        handler = ConnectionHandler(
            store: store,
            offers: offers,
            sink: sink,
            now: { now },
            random: { count in
                if !box.used {
                    box.used = true
                    return serverNonce
                }
                return Bytes.random(count)
            }
        )
    }

    func seal(
        header: ItemHeader,
        payload: Data,
        masterKey: Data? = nil,
        pairingId: Data? = nil,
        serverNonce: Data? = nil,
        clientNonce: Data? = nil,
        iv: Data? = nil
    ) throws -> SealedRequest {
        let pid = pairingId ?? self.pairingId
        let nonce = clientNonce ?? self.clientNonce
        let server = serverNonce ?? self.serverNonce
        let iv = iv ?? requestIV
        let master = masterKey ?? key
        let derived = TrayCrypto.clientToServerKey(
            pairingKey: master,
            serverNonce: server,
            clientNonce: nonce
        )
        return try RequestWire.seal(
            header: header,
            payload: payload,
            pairingId: pid,
            clientNonce: nonce,
            iv: iv,
            serverNonce: server,
            key: derived
        )
    }

    func run(_ sealed: SealedRequest, bodyOverride: Data? = nil) -> FakeChannel {
        let body = bodyOverride ?? sealed.ciphertextAndTag
        let channel = FakeChannel(input: sealed.prefix + body)
        handler.handle(channel)
        return channel
    }

    func response(
        _ channel: FakeChannel,
        masterKey: Data? = nil,
        clientNonce: Data? = nil
    ) throws -> ServerResponse {
        let greeting = try Greeting.parse(channel.output.slice(0, 36))
        XCTAssertEqual(greeting.serverNonce, serverNonce)
        let frame = channel.output.slice(36, channel.output.count)
        let derived = TrayCrypto.serverToClientKey(
            pairingKey: masterKey ?? key,
            serverNonce: serverNonce,
            clientNonce: clientNonce ?? self.clientNonce
        )
        return try ResponseWire.open(
            frame,
            key: derived,
            serverNonce: serverNonce,
            clientNonce: clientNonce ?? self.clientNonce
        )
    }

    func assertSilent(_ channel: FakeChannel) {
        XCTAssertEqual(channel.output.count, 36)
        XCTAssertTrue(channel.closed)
    }
}

final class ConnectionHandlerTests: XCTestCase {
    func testValidTextIsDeliveredExactlyOnce() throws {
        let harness = Harness()
        let text = "hello 👋 https://example.com/a?b=c"
        let payload = Data(text.utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload
        )
        let channel = harness.run(sealed)

        XCTAssertEqual(try harness.response(channel), .ok)
        XCTAssertEqual(harness.sink.items, [.text(text)])
        XCTAssertTrue(channel.closed)
        XCTAssertEqual(channel.readCounts, [68, sealed.ciphertextAndTag.count])
    }

    func testValidImageIsDelivered() throws {
        let harness = Harness()
        let payload = Bytes.random(256)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .image, mime: "image/jpeg", length: payload.count),
            payload: payload
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(try harness.response(channel), .ok)
        XCTAssertEqual(harness.sink.items, [.image(payload, mime: "image/jpeg")])
    }

    func testWrongKeyGetsNoResponseAndNoClipboardWrite() throws {
        let harness = Harness()
        let wrong = Bytes.random(32)
        let payload = Data("secret".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload,
            masterKey: wrong
        )
        let channel = harness.run(sealed)
        harness.assertSilent(channel)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testFlippedCiphertextByteGetsNoResponse() throws {
        let harness = Harness()
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload
        )
        var body = sealed.ciphertextAndTag
        body[body.count - 1] ^= 0xff
        let channel = harness.run(sealed, bodyOverride: body)
        harness.assertSilent(channel)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testFlippedHeaderByteGetsNoResponse() throws {
        let harness = Harness()
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload
        )
        var body = sealed.ciphertextAndTag
        body[0] ^= 0x01
        let channel = harness.run(sealed, bodyOverride: body)
        harness.assertSilent(channel)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testReplayAgainstFreshNonceGetsNoResponse() throws {
        let harness = Harness(serverNonce: Bytes.random(32))
        let sealedNonce = Bytes.random(32)
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload,
            serverNonce: sealedNonce
        )
        let channel = harness.run(sealed)
        harness.assertSilent(channel)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testUnknownPairingIdGetsNoResponseAndReadsNoBody() throws {
        let harness = Harness()
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload,
            masterKey: Bytes.random(32),
            pairingId: Bytes.random(16)
        )
        let channel = harness.run(sealed)
        harness.assertSilent(channel)
        XCTAssertEqual(channel.readCounts, [68])
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testOversizedCtLenIsRejectedBeforeBodyRead() throws {
        let harness = Harness()
        var prefix = Data("CLP1".utf8)
        prefix += Bytes.random(16)
        prefix += Bytes.random(32)
        prefix += Bytes.random(12)
        prefix += Bytes.be32(Limits.maxRequestCiphertext + 1)
        let channel = FakeChannel(input: prefix)
        harness.handler.handle(channel)
        harness.assertSilent(channel)
        XCTAssertEqual(channel.readCounts, [68])
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testTruncatedBodyGetsNoResponse() throws {
        let harness = Harness()
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload
        )
        let channel = harness.run(
            sealed,
            bodyOverride: sealed.ciphertextAndTag.dropLast(1)
        )
        harness.assertSilent(channel)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testLengthMismatchIsInvalidPayloadAndClipboardUntouched() throws {
        let harness = Harness()
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count + 1),
            payload: payload
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(try harness.response(channel), .error("invalid_payload"))
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testUnsupportedImageTypeIsRejectedBeforeClipboard() throws {
        let harness = Harness()
        let payload = Bytes.random(32)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .image, mime: "image/gif", length: payload.count),
            payload: payload
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(try harness.response(channel), .error("unsupported_type"))
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testClipboardFailureIsReportedAndLeavesItemsEmpty() throws {
        let harness = Harness()
        harness.sink.error = .clipboardFailed
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(try harness.response(channel), .error("clipboard_failed"))
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testPairingSucceedsOnlyWhenOfferIsLive() throws {
        let harness = Harness(stored: false)
        let offer = harness.offers.create(now: harness.now)
        let label = Data("Pixel 10a".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
            payload: label,
            masterKey: offer.key,
            pairingId: offer.pairingId
        )
        let channel = harness.run(sealed)

        XCTAssertEqual(try harness.response(channel, masterKey: offer.key), .ok)
        let stored = harness.store.load()
        XCTAssertEqual(stored?.key, offer.key)
        XCTAssertEqual(stored?.pairingId, offer.pairingId)
        XCTAssertEqual(stored?.phoneLabel, "Pixel 10a")
        XCTAssertEqual(harness.offers.current()?.used, true)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }

    func testExpiredOfferIsRejectedWithDistinctCode() throws {
        let harness = Harness(stored: false)
        let offer = harness.offers.create(
            now: harness.now.addingTimeInterval(-(Limits.pairingOfferLifetime + 1))
        )
        let label = Data("Pixel".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
            payload: label,
            masterKey: offer.key,
            pairingId: offer.pairingId
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(
            try harness.response(channel, masterKey: offer.key),
            .error("pairing_expired")
        )
        XCTAssertNil(harness.store.load())
    }

    func testReusedOfferAndReusedPairingAreRejected() throws {
        let harness = Harness(stored: false)
        let offer = harness.offers.create(now: harness.now)
        harness.offers.markUsed(pairingId: offer.pairingId)
        let label = Data("Pixel".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
            payload: label,
            masterKey: offer.key,
            pairingId: offer.pairingId
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(
            try harness.response(channel, masterKey: offer.key),
            .error("pairing_reused")
        )
        XCTAssertNil(harness.store.load())

        let paired = Harness(stored: true)
        let sealedAgain = try paired.seal(
            header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
            payload: label
        )
        let channelAgain = paired.run(sealedAgain)
        XCTAssertEqual(try paired.response(channelAgain), .error("pairing_reused"))
    }

    func testPairingWithUnknownIdIsSilent() throws {
        let harness = Harness(stored: false)
        let label = Data("Pixel".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
            payload: label,
            masterKey: Bytes.random(32),
            pairingId: Bytes.random(16)
        )
        let channel = harness.run(sealed)
        harness.assertSilent(channel)
        XCTAssertNil(harness.store.load())
    }

    func testPairLabelOverLimitIsInvalidPayload() throws {
        let harness = Harness(stored: false)
        let offer = harness.offers.create(now: harness.now)
        let label = Data(repeating: 0x41, count: Limits.maxPairLabelBytes + 1)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
            payload: label,
            masterKey: offer.key,
            pairingId: offer.pairingId
        )
        let channel = harness.run(sealed)
        XCTAssertEqual(
            try harness.response(channel, masterKey: offer.key),
            .error("invalid_payload")
        )
        XCTAssertNil(harness.store.load())
    }

    func testUnpairMakesStoredPhoneSilent() throws {
        let harness = Harness()
        try harness.store.delete()
        let payload = Data("hello".utf8)
        let sealed = try harness.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload
        )
        let channel = harness.run(sealed)
        harness.assertSilent(channel)
        XCTAssertTrue(harness.sink.items.isEmpty)
    }
}

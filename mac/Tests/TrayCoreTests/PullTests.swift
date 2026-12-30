import Foundation
@testable import TrayCore
import XCTest

private final class FakeSource: ClipboardSource {
    var item: ReceivedItem?
    var error: Error?

    func readLatest() throws -> ReceivedItem? {
        if let error { throw error }
        return item
    }
}

final class PullTests: XCTestCase {
    private func makeHandler(
        source: ClipboardSource?,
        stored: Bool = true
    ) -> (
        handler: ConnectionHandler,
        key: Data,
        pairingId: Data,
        serverNonce: Data,
        offers: PairingOfferStore
    ) {
        let key = Bytes.random(32)
        let pairingId = Bytes.random(16)
        let serverNonce = Bytes.random(32)
        let store = InMemoryPairingStore(
            pairing: stored ? StoredPairing(key: key, pairingId: pairingId) : nil
        )
        let offers = PairingOfferStore()
        let box = NonceBox()
        let handler = ConnectionHandler(
            store: store,
            offers: offers,
            sink: FakeSink(),
            source: source,
            random: { count in
                if !box.used {
                    box.used = true
                    return serverNonce
                }
                return Bytes.random(count)
            }
        )
        return (handler, key, pairingId, serverNonce, offers)
    }

    private func sendPull(
        handler: ConnectionHandler,
        key: Data,
        pairingId: Data,
        serverNonce: Data,
        mime: String = "text/plain",
        payload: Data = Data()
    ) throws -> (FakeChannel, Data) {
        let clientNonce = Bytes.random(32)
        let c2s = TrayCrypto.clientToServerKey(
            pairingKey: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
        let sealed = try RequestWire.seal(
            header: ItemHeader(kind: .pull, mime: mime, length: payload.count),
            payload: payload,
            pairingId: pairingId,
            clientNonce: clientNonce,
            iv: Bytes.random(12),
            serverNonce: serverNonce,
            key: c2s
        )
        let channel = FakeChannel(input: sealed.encoded)
        handler.handle(channel)
        return (channel, clientNonce)
    }

    func testPullReturnsText() throws {
        let source = FakeSource()
        source.item = .text("Hello from Mac 🚀")
        let env = makeHandler(source: source)

        let (channel, clientNonce) = try sendPull(
            handler: env.handler,
            key: env.key,
            pairingId: env.pairingId,
            serverNonce: env.serverNonce
        )
        XCTAssertTrue(channel.closed)
        XCTAssertGreaterThan(channel.output.count, Limits.greetingBytes)
        let responseFrame = Data(channel.output.dropFirst(Limits.greetingBytes))
        let s2c = TrayCrypto.serverToClientKey(
            pairingKey: env.key,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        let parsed = try PullResponseWire.open(
            responseFrame,
            key: s2c,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        XCTAssertEqual(parsed, .text("Hello from Mac 🚀"))
    }

    func testPullReturnsImage() throws {
        let pngBytes = Data([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a, 0x01, 0x02])
        let source = FakeSource()
        source.item = .image(pngBytes, mime: "image/png")
        let env = makeHandler(source: source)

        let (channel, clientNonce) = try sendPull(
            handler: env.handler,
            key: env.key,
            pairingId: env.pairingId,
            serverNonce: env.serverNonce
        )
        let responseFrame = Data(channel.output.dropFirst(Limits.greetingBytes))
        let s2c = TrayCrypto.serverToClientKey(
            pairingKey: env.key,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        let parsed = try PullResponseWire.open(
            responseFrame,
            key: s2c,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        XCTAssertEqual(parsed, .image(pngBytes, mime: "image/png"))
    }

    func testPullReturnsEmptyWhenNoItem() throws {
        let source = FakeSource()
        source.item = nil
        let env = makeHandler(source: source)

        let (channel, clientNonce) = try sendPull(
            handler: env.handler,
            key: env.key,
            pairingId: env.pairingId,
            serverNonce: env.serverNonce
        )
        let responseFrame = Data(channel.output.dropFirst(Limits.greetingBytes))
        let s2c = TrayCrypto.serverToClientKey(
            pairingKey: env.key,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        let parsed = try PullResponseWire.open(
            responseFrame,
            key: s2c,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        XCTAssertEqual(parsed, .empty)
    }

    func testPullRejectsNonEmptyPayloadWithError() throws {
        let source = FakeSource()
        source.item = .text("secret")
        let env = makeHandler(source: source)

        let (channel, clientNonce) = try sendPull(
            handler: env.handler,
            key: env.key,
            pairingId: env.pairingId,
            serverNonce: env.serverNonce,
            payload: Data("extra".utf8)
        )
        let responseFrame = Data(channel.output.dropFirst(Limits.greetingBytes))
        let s2c = TrayCrypto.serverToClientKey(
            pairingKey: env.key,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        let parsed = try PullResponseWire.open(
            responseFrame,
            key: s2c,
            serverNonce: env.serverNonce,
            clientNonce: clientNonce
        )
        XCTAssertEqual(parsed, .error(ProtocolCode.invalidPayload))
    }

    func testPullClosedSilentlyForUnknownKeyOrPairingOffer() throws {
        let source = FakeSource()
        source.item = .text("do not leak")
        let env = makeHandler(source: source, stored: false)
        let offer = env.offers.create()

        let (channel, _) = try sendPull(
            handler: env.handler,
            key: offer.key,
            pairingId: offer.pairingId,
            serverNonce: env.serverNonce
        )
        XCTAssertTrue(channel.closed)
        XCTAssertEqual(channel.output.count, Limits.greetingBytes)
    }

    func testPullResponseWireRejectsTamperedCiphertext() throws {
        let key = Bytes.random(32)
        let sNonce = Bytes.random(32)
        let cNonce = Bytes.random(32)
        var frame = try PullResponseWire.seal(
            .text("hello"),
            key: key,
            serverNonce: sNonce,
            clientNonce: cNonce,
            iv: Bytes.random(12)
        )
        frame[frame.count - 1] ^= 0xff
        XCTAssertThrowsError(
            try PullResponseWire.open(frame, key: key, serverNonce: sNonce, clientNonce: cNonce)
        )
    }
}

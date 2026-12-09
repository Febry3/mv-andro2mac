import Foundation
import Network
@testable import TrayCore
import XCTest

final class RealSocketTests: XCTestCase {
    private final class Retainer {
        let lock = NSLock()
        var queues: [DispatchQueue] = []
        func keep(_ queue: DispatchQueue) {
            lock.lock()
            queues.append(queue)
            lock.unlock()
        }
    }

    private var listener: NWListener?
    private var retainer: Retainer?

    override func tearDown() {
        listener?.cancel()
        listener = nil
        retainer = nil
    }

    private func startServer(
        store: PairingStore,
        offers: PairingOfferStore,
        sink: ClipboardSink
    ) throws -> UInt16 {
        let queue = DispatchQueue(label: "dev.febry.tray.test.server")
        let listener = try NWListener(using: .tcp, on: .any)
        let ready = DispatchSemaphore(value: 0)
        var boundPort: UInt16?
        listener.stateUpdateHandler = { state in
            switch state {
            case .ready:
                boundPort = listener.port?.rawValue
                ready.signal()
            case .failed:
                ready.signal()
            default:
                break
            }
        }
        let retainer = Retainer()
        let handler = ConnectionHandler(store: store, offers: offers, sink: sink)
        listener.newConnectionHandler = { connection in
            let connectionQueue = DispatchQueue(
                label: "dev.febry.tray.test.connection.\(UUID().uuidString)"
            )
            retainer.keep(connectionQueue)
            let channel = NWConnectionChannel(connection: connection)
            channel.start()
            connectionQueue.async {
                handler.handle(channel)
            }
        }
        listener.start(queue: queue)
        self.listener = listener
        self.retainer = retainer
        guard ready.wait(timeout: .now() + 5) == .success, let port = boundPort else {
            throw TrayWireError.connectionLimit
        }
        return port
    }

    private func connect(port: UInt16) -> NWConnectionChannel {
        let connection = NWConnection(
            host: "127.0.0.1",
            port: NWEndpoint.Port(rawValue: port)!,
            using: .tcp
        )
        let channel = NWConnectionChannel(connection: connection)
        channel.start()
        return channel
    }

    private func greetingNonce(_ channel: NWConnectionChannel) throws -> Data {
        try Greeting.parse(channel.readExactly(Limits.greetingBytes)).serverNonce
    }

    private func readResponse(
        _ channel: NWConnectionChannel,
        serverNonce: Data,
        clientNonce: Data,
        pairingKey: Data
    ) throws -> ServerResponse {
        let prefix = try channel.readExactly(Limits.responsePrefixBytes)
        guard let length = Bytes.readBE32(prefix, at: 0) else {
            throw TrayWireError.badResponse
        }
        let body = try channel.readExactly(length)
        let frame = prefix + body
        let key = TrayCrypto.serverToClientKey(
            pairingKey: pairingKey,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
        return try ResponseWire.open(
            frame,
            key: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
    }

    func testTextOverRealTCP() throws {
        let store = InMemoryPairingStore(
            pairing: StoredPairing(key: Bytes.random(32), pairingId: Bytes.random(16))
        )
        let pairing = try XCTUnwrap(store.load())
        let offers = PairingOfferStore()
        let sink = FakeSink()
        let port = try startServer(store: store, offers: offers, sink: sink)

        let channel = connect(port: port)
        let serverNonce = try greetingNonce(channel)
        let clientNonce = Bytes.random(32)
        let text = "real socket 👋 https://example.com"
        let payload = Data(text.utf8)
        let sealed = try RequestWire.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload,
            pairingId: pairing.pairingId,
            clientNonce: clientNonce,
            iv: Bytes.random(12),
            serverNonce: serverNonce,
            key: TrayCrypto.clientToServerKey(
                pairingKey: pairing.key,
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
        )
        try channel.write(sealed.encoded)
        let response = try readResponse(
            channel,
            serverNonce: serverNonce,
            clientNonce: clientNonce,
            pairingKey: pairing.key
        )
        XCTAssertEqual(response, .ok)
        XCTAssertEqual(sink.items, [.text(text)])
        channel.close()
    }

    func testWrongKeyOverRealTCPClosesWithoutResponse() throws {
        let store = InMemoryPairingStore(
            pairing: StoredPairing(key: Bytes.random(32), pairingId: Bytes.random(16))
        )
        let pairing = try XCTUnwrap(store.load())
        let sink = FakeSink()
        let port = try startServer(
            store: store,
            offers: PairingOfferStore(),
            sink: sink
        )

        let channel = connect(port: port)
        let serverNonce = try greetingNonce(channel)
        let clientNonce = Bytes.random(32)
        let payload = Data("do not copy".utf8)
        let sealed = try RequestWire.seal(
            header: ItemHeader(kind: .text, mime: "text/plain", length: payload.count),
            payload: payload,
            pairingId: pairing.pairingId,
            clientNonce: clientNonce,
            iv: Bytes.random(12),
            serverNonce: serverNonce,
            key: TrayCrypto.clientToServerKey(
                pairingKey: Bytes.random(32),
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
        )
        try channel.write(sealed.encoded)
        XCTAssertThrowsError(try channel.readExactly(1))
        XCTAssertTrue(sink.items.isEmpty)
        channel.close()
    }

    func testPairingOverRealTCPIsSingleUse() throws {
        let store = InMemoryPairingStore()
        let offers = PairingOfferStore()
        let offer = offers.create()
        let sink = FakeSink()
        let port = try startServer(store: store, offers: offers, sink: sink)

        func sendPair() throws -> ServerResponse {
            let channel = connect(port: port)
            let serverNonce = try greetingNonce(channel)
            let clientNonce = Bytes.random(32)
            let label = Data("Pixel 10a".utf8)
            let sealed = try RequestWire.seal(
                header: ItemHeader(kind: .pair, mime: "text/plain", length: label.count),
                payload: label,
                pairingId: offer.pairingId,
                clientNonce: clientNonce,
                iv: Bytes.random(12),
                serverNonce: serverNonce,
                key: TrayCrypto.clientToServerKey(
                    pairingKey: offer.key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
            )
            try channel.write(sealed.encoded)
            let response = try readResponse(
                channel,
                serverNonce: serverNonce,
                clientNonce: clientNonce,
                pairingKey: offer.key
            )
            channel.close()
            return response
        }

        XCTAssertEqual(try sendPair(), .ok)
        XCTAssertEqual(store.load()?.pairingId, offer.pairingId)
        XCTAssertEqual(store.load()?.phoneLabel, "Pixel 10a")
        XCTAssertEqual(try sendPair(), .error("pairing_reused"))
    }
}

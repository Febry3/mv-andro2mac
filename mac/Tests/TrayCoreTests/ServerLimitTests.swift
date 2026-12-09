import Foundation
import Network
@testable import TrayCore
import XCTest

final class ServerLimitTests: XCTestCase {
    private var server: TrayServer?
    private var listener: NWListener?
    private let retained = NSMutableArray()

    override func tearDown() {
        server = nil
        listener?.cancel()
        listener = nil
        retained.removeAllObjects()
    }

    private func client(
        port: UInt16,
        idleTimeout: TimeInterval = 3,
        totalTimeout: TimeInterval = 5
    ) -> NWConnectionChannel {
        let connection = NWConnection(
            host: "127.0.0.1",
            port: NWEndpoint.Port(rawValue: port)!,
            using: .tcp
        )
        let channel = NWConnectionChannel(
            connection: connection,
            idleTimeout: idleTimeout,
            totalTimeout: totalTimeout
        )
        channel.start()
        return channel
    }

    func testServerRefusesAFifthConcurrentConnection() throws {
        let server = TrayServer(
            store: InMemoryPairingStore(
                pairing: StoredPairing(key: Bytes.random(32), pairingId: Bytes.random(16))
            ),
            offers: PairingOfferStore(),
            sink: FakeSink(),
            macId: Bytes.random(16),
            advertise: false
        )
        self.server = server
        let ready = expectation(description: "listener ready")
        var boundPort: UInt16?
        server.onReady = { port in
            boundPort = port
            ready.fulfill()
        }
        server.start()
        wait(for: [ready], timeout: 5)
        let port = try XCTUnwrap(boundPort)

        var held: [NWConnectionChannel] = []
        for _ in 0..<Limits.maxConnections {
            let channel = client(port: port)
            XCTAssertEqual(try channel.readExactly(36).count, 36)
            held.append(channel)
        }
        let fifth = client(port: port)
        XCTAssertThrowsError(try fifth.readExactly(36)) { error in
            // Closed immediately by the connection cap, not by the idle timeout.
            XCTAssertNotEqual(error as? TrayWireError, .timedOut)
        }
        held.forEach { $0.close() }
        fifth.close()
    }

    func testIdleReadTimeout() throws {
        let queue = DispatchQueue(label: "dev.febry.tray.test.silent")
        let listener = try NWListener(using: .tcp, on: .any)
        let ready = expectation(description: "listener ready")
        var boundPort: UInt16?
        var heldConnections: [NWConnection] = []
        let lock = NSLock()
        listener.stateUpdateHandler = { state in
            if case .ready = state {
                boundPort = listener.port?.rawValue
                ready.fulfill()
            }
        }
        listener.newConnectionHandler = { connection in
            lock.lock()
            heldConnections.append(connection)
            lock.unlock()
            connection.start(queue: queue)
        }
        listener.start(queue: queue)
        self.listener = listener
        wait(for: [ready], timeout: 5)
        let port = try XCTUnwrap(boundPort)

        let channel = client(port: port, idleTimeout: 0.3, totalTimeout: 3)
        let started = Date()
        XCTAssertThrowsError(try channel.readExactly(1)) { error in
            XCTAssertEqual(error as? TrayWireError, .timedOut)
        }
        XCTAssertLessThan(Date().timeIntervalSince(started), 2)
        channel.close()
    }
}

import Foundation
import Network
import TrayCore

final class NWConnectionChannel: ByteChannel {
    private final class ReceiveBox {
        var data: Data?
        var complete = false
        var error: Error?
    }

    private let connection: NWConnection
    private let queue: DispatchQueue
    private let idleTimeout: TimeInterval
    private let deadline: Date
    private let lock = NSLock()
    private var closed = false

    init(
        connection: NWConnection,
        queue: DispatchQueue,
        idleTimeout: TimeInterval = Limits.idleReadTimeout,
        totalTimeout: TimeInterval = Limits.connectionTimeout
    ) {
        self.connection = connection
        self.queue = queue
        self.idleTimeout = idleTimeout
        self.deadline = Date().addingTimeInterval(totalTimeout)
    }

    func start() {
        connection.start(queue: queue)
    }

    func readExactly(_ count: Int) throws -> Data {
        var buffer = Data()
        while buffer.count < count {
            let remainingTotal = deadline.timeIntervalSinceNow
            guard remainingTotal > 0 else { throw TrayWireError.timedOut }
            let wait = min(idleTimeout, remainingTotal)
            let semaphore = DispatchSemaphore(value: 0)
            let box = ReceiveBox()
            let maximum = min(count - buffer.count, 64 * 1024)
            connection.receive(
                minimumIncompleteLength: 1,
                maximumLength: maximum
            ) { data, _, isComplete, error in
                box.data = data
                box.complete = isComplete
                box.error = error
                semaphore.signal()
            }
            guard semaphore.wait(timeout: .now() + wait) == .success else {
                throw TrayWireError.timedOut
            }
            if let error = box.error {
                throw error
            }
            if let data = box.data, !data.isEmpty {
                buffer.append(data)
            }
            if buffer.count < count, box.complete {
                throw TrayWireError.truncated
            }
        }
        return buffer
    }

    func write(_ data: Data) throws {
        let remaining = deadline.timeIntervalSinceNow
        guard remaining > 0 else { throw TrayWireError.timedOut }
        let semaphore = DispatchSemaphore(value: 0)
        let box = ReceiveBox()
        connection.send(
            content: data,
            completion: .contentProcessed { error in
                box.error = error
                semaphore.signal()
            }
        )
        guard semaphore.wait(timeout: .now() + remaining) == .success else {
            throw TrayWireError.timedOut
        }
        if let error = box.error {
            throw error
        }
    }

    func close() {
        lock.lock()
        let alreadyClosed = closed
        closed = true
        lock.unlock()
        if !alreadyClosed {
            connection.cancel()
        }
    }
}

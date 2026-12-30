import Darwin
import Foundation

public struct DiscoveryBeacon: Equatable {
    public let port: UInt16
    public let macId: Data

    public init(port: UInt16, macId: Data) {
        self.port = port
        self.macId = macId
    }
}

/// Small UDP broadcast fallback for networks where multicast (Bonjour) between
/// clients is filtered. It carries only the public service name, port and macId.
public enum LocalDiscovery {
    public static let port: UInt16 = 42424
    public static let request = "TRAY-DISCOVER 1"
    public static let maxPacketBytes = 128

    public static func serviceName(macId: Data) -> String {
        "Tray-\(macId.prefix(2).hexString)"
    }

    public static func requestData() -> Data {
        Data(request.utf8)
    }

    public static func isRequest(_ data: Data) -> Bool {
        data.count <= maxPacketBytes && data == requestData()
    }

    public static func response(port: UInt16, macId: Data) -> Data {
        Data("TRAY-HERE 1 \(port) \(macId.base64URLString)".utf8)
    }

    public static func parseResponse(_ data: Data) -> DiscoveryBeacon? {
        guard data.count <= maxPacketBytes,
              data.allSatisfy({ $0 >= 0x20 && $0 <= 0x7e }),
              let text = String(data: data, encoding: .utf8)
        else {
            return nil
        }
        let parts = text.split(separator: " ", omittingEmptySubsequences: false)
        guard parts.count == 4,
              parts[0] == "TRAY-HERE",
              parts[1] == "1",
              let port = UInt16(parts[2]),
              port > 0,
              let mac = Data(base64URL: String(parts[3])),
              mac.count == Limits.pairingIdBytes
        else {
            return nil
        }
        return DiscoveryBeacon(port: port, macId: mac)
    }
}

/// Answers UDP broadcast discovery requests on the fixed discovery port.
/// Runs entirely on the TrayServer queue; `portProvider` returns the current
/// TCP port once the Bonjour/TCP listener is ready.
final class LocalDiscoveryResponder {
    private let macId: Data
    private let bindPort: UInt16
    private let portProvider: () -> UInt16?
    private var queue: DispatchQueue?
    private var fileDescriptor: Int32 = -1
    private var source: DispatchSourceRead?

    init(
        macId: Data,
        port: UInt16 = LocalDiscovery.port,
        portProvider: @escaping () -> UInt16?
    ) {
        self.macId = macId
        self.bindPort = port
        self.portProvider = portProvider
    }

    func start(queue: DispatchQueue) {
        guard source == nil else { return }
        self.queue = queue
        let fd = socket(AF_INET, SOCK_DGRAM, 0)
        guard fd >= 0 else { return }

        var reuse: Int32 = 1
        setsockopt(fd, SOL_SOCKET, SO_REUSEADDR, &reuse, socklen_t(MemoryLayout<Int32>.size))
        let flags = fcntl(fd, F_GETFL, 0)
        if flags >= 0 {
            _ = fcntl(fd, F_SETFL, flags | O_NONBLOCK)
        }

        var address = sockaddr_in()
        address.sin_len = UInt8(MemoryLayout<sockaddr_in>.size)
        address.sin_family = sa_family_t(AF_INET)
        address.sin_port = bindPort.bigEndian
        address.sin_addr = in_addr(s_addr: INADDR_ANY)
        let bound = withUnsafePointer(to: &address) { pointer in
            pointer.withMemoryRebound(to: sockaddr.self, capacity: 1) { socketAddress in
                bind(fd, socketAddress, socklen_t(MemoryLayout<sockaddr_in>.size))
            }
        }
        guard bound == 0 else {
            close(fd)
            return
        }

        let readSource = DispatchSource.makeReadSource(fileDescriptor: fd, queue: queue)
        readSource.setEventHandler { [weak self] in
            self?.receive(on: fd)
        }
        readSource.setCancelHandler {
            close(fd)
        }
        fileDescriptor = fd
        source = readSource
        readSource.resume()
    }

    func stop() {
        source?.cancel()
        source = nil
        fileDescriptor = -1
    }

    deinit {
        stop()
    }

    private func receive(on fd: Int32) {
        var buffer = [UInt8](repeating: 0, count: LocalDiscovery.maxPacketBytes + 1)
        while true {
            var sender = sockaddr_in()
            var senderLength = socklen_t(MemoryLayout<sockaddr_in>.size)
            let received = withUnsafeMutablePointer(to: &sender) { senderPointer in
                senderPointer.withMemoryRebound(to: sockaddr.self, capacity: 1) { socketAddress in
                    buffer.withUnsafeMutableBytes { raw in
                        recvfrom(
                            fd,
                            raw.baseAddress,
                            raw.count,
                            0,
                            socketAddress,
                            &senderLength
                        )
                    }
                }
            }
            guard received > 0 else { return }
            let data = Data(buffer[0..<received])
            guard LocalDiscovery.isRequest(data), let port = portProvider() else {
                continue
            }
            let response = LocalDiscovery.response(port: port, macId: macId)
            response.withUnsafeBytes { raw in
                _ = withUnsafePointer(to: &sender) { senderPointer in
                    senderPointer.withMemoryRebound(to: sockaddr.self, capacity: 1) { socketAddress in
                        sendto(
                            fd,
                            raw.baseAddress,
                            raw.count,
                            0,
                            socketAddress,
                            senderLength
                        )
                    }
                }
            }
        }
    }
}

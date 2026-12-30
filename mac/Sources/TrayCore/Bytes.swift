import CoreFoundation
import Foundation
import Security

public enum Limits {
    /// Four-byte greeting and request magic. Kept from the original handoff.
    public static let magic = Data("CLP1".utf8)

    public static let keyBytes = 32
    public static let pairingIdBytes = 16
    public static let nonceBytes = 32
    public static let ivBytes = 12
    public static let tagBytes = 16

    public static let greetingBytes = 4 + nonceBytes          // 36
    public static let requestPrefixBytes = 4 + pairingIdBytes + nonceBytes + ivBytes + 4 // 68
    public static let responsePrefixBytes = 4 + ivBytes       // 16

    public static let maxHeaderBytes = 4096
    public static let maxTextBytes = 1 << 20                  // 1 MiB
    public static let maxImageBytes = 20 << 20                // 20 MiB
    public static let maxPairLabelBytes = 128
    public static let maxImagePixels = 50_000_000

    public static let maxRequestCiphertext =
        4 + maxHeaderBytes + maxImageBytes + tagBytes         // 20,975,636

    public static let maxResponseCiphertext = 4096
    public static let maxPullResponseCiphertext =
        4 + maxHeaderBytes + maxImageBytes + tagBytes         // 20,975,636

    public static let idleReadTimeout: TimeInterval = 10
    public static let connectionTimeout: TimeInterval = 60
    public static let maxConnections = 4
    public static let pairingOfferLifetime: TimeInterval = 120
    public static let discoveryTimeout: TimeInterval = 10
}

public enum Bytes {
    public static func random(_ count: Int) -> Data {
        var bytes = [UInt8](repeating: 0, count: count)
        let status = bytes.withUnsafeMutableBytes { buffer in
            SecRandomCopyBytes(kSecRandomDefault, count, buffer.baseAddress!)
        }
        precondition(status == errSecSuccess, "system randomness unavailable")
        return Data(bytes)
    }

    public static func be32(_ value: Int) -> Data {
        precondition(value >= 0 && value <= Int(UInt32.max))
        let v = UInt32(value)
        return Data([
            UInt8((v >> 24) & 0xff),
            UInt8((v >> 16) & 0xff),
            UInt8((v >> 8) & 0xff),
            UInt8(v & 0xff),
        ])
    }

    public static func readBE32(_ data: Data, at offset: Int) -> Int? {
        guard offset >= 0, offset + 4 <= data.count else { return nil }
        let bytes = [UInt8](data)
        let value = UInt32(bytes[offset]) << 24
            | UInt32(bytes[offset + 1]) << 16
            | UInt32(bytes[offset + 2]) << 8
            | UInt32(bytes[offset + 3])
        return Int(value)
    }
}

extension Data {
    public func slice(_ start: Int, _ end: Int) -> Data {
        precondition(start >= 0 && end >= start && end <= count)
        let lower = index(self.startIndex, offsetBy: start)
        let upper = index(self.startIndex, offsetBy: end)
        return Data(self[lower..<upper])
    }

    public var hexString: String {
        map { String(format: "%02x", $0) }.joined()
    }

    public init?(hex: String) {
        guard hex.count % 2 == 0 else { return nil }
        var bytes = [UInt8]()
        bytes.reserveCapacity(hex.count / 2)
        var index = hex.startIndex
        while index < hex.endIndex {
            let next = hex.index(index, offsetBy: 2)
            guard let byte = UInt8(hex[index..<next], radix: 16) else { return nil }
            bytes.append(byte)
            index = next
        }
        self.init(bytes)
    }

    public var base64URLString: String {
        base64EncodedString()
            .replacingOccurrences(of: "+", with: "-")
            .replacingOccurrences(of: "/", with: "_")
            .replacingOccurrences(of: "=", with: "")
    }

    public init?(base64URL string: String) {
        guard string.rangeOfCharacter(from: CharacterSet(charactersIn: "+/=")) == nil else {
            return nil
        }
        var value = string
            .replacingOccurrences(of: "-", with: "+")
            .replacingOccurrences(of: "_", with: "/")
        let remainder = value.count % 4
        if remainder != 0 {
            value += String(repeating: "=", count: 4 - remainder)
        }
        guard let data = Data(base64Encoded: value) else { return nil }
        self = data
    }
}

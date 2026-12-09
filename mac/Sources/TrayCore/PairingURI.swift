import Foundation

public enum TXTRecord {
    /// Encodes DNS-SD TXT record data: a sequence of length-prefixed key=value
    /// strings, each at most 255 bytes.
    public static func encode(_ pairs: [(String, String)]) -> Data {
        var output = Data()
        for (key, value) in pairs {
            let entry = Data("\(key)=\(value)".utf8)
            guard !entry.isEmpty, entry.count <= 255 else { continue }
            output.append(UInt8(entry.count))
            output.append(entry)
        }
        return output
    }

    public static func decode(_ data: Data) -> [String: String] {
        var result: [String: String] = [:]
        let bytes = [UInt8](data)
        var index = 0
        while index < bytes.count {
            let length = Int(bytes[index])
            index += 1
            guard length > 0, index + length <= bytes.count else { break }
            let entry = Data(bytes[index..<(index + length)])
            index += length
            guard let string = String(data: entry, encoding: .utf8),
                  let equals = string.firstIndex(of: "=")
            else { continue }
            let key = String(string[..<equals])
            let value = String(string[string.index(after: equals)...])
            result[key] = value
        }
        return result
    }
}

public struct PairingURI: Equatable {
    public let macId: Data
    public let pairingId: Data
    public let key: Data

    public init(macId: Data, pairingId: Data, key: Data) {
        self.macId = macId
        self.pairingId = pairingId
        self.key = key
    }

    public var string: String {
        "tray://pair?v=1&mac=\(macId.base64URLString)&pid=\(pairingId.base64URLString)&k=\(key.base64URLString)"
    }

    public init?(parsing string: String) {
        guard string.count <= 512,
              let components = URLComponents(string: string),
              components.scheme == "tray",
              components.host == "pair",
              (components.path.isEmpty || components.path == "/")
        else {
            return nil
        }
        var values: [String: String] = [:]
        for item in components.queryItems ?? [] {
            guard let value = item.value, values[item.name] == nil else { return nil }
            values[item.name] = value
        }
        guard values.count == 4,
              values["v"] == "1",
              let macString = values["mac"], let mac = Data(base64URL: macString),
              let pidString = values["pid"], let pid = Data(base64URL: pidString),
              let keyString = values["k"], let key = Data(base64URL: keyString),
              mac.count == 16,
              pid.count == Limits.pairingIdBytes,
              key.count == Limits.keyBytes
        else {
            return nil
        }
        self.init(macId: mac, pairingId: pid, key: key)
    }
}

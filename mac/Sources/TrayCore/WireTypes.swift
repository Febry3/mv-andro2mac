import CoreFoundation
import Foundation

public enum TrayWireError: Error, Equatable {
    case truncated
    case badGreeting
    case badPrefix
    case oversizedCiphertext
    case authenticationFailed
    case malformedHeader
    case unsupportedType
    case invalidPayload
    case badResponse
    case timedOut
    case connectionLimit
}

public enum ProtocolCode {
    public static let unsupportedType = "unsupported_type"
    public static let invalidPayload = "invalid_payload"
    public static let clipboardFailed = "clipboard_failed"
    public static let pairingExpired = "pairing_expired"
    public static let pairingReused = "pairing_reused"
}

public enum ItemKind: String, CaseIterable {
    case text
    case image
    case pair
    case pull
}

public struct ItemHeader: Equatable {
    public static let imageMIMETypes: Set<String> = [
        "image/png", "image/jpeg", "image/webp", "image/heic",
    ]
    public static let textMIMEType = "text/plain"

    public let kind: ItemKind
    public let mime: String
    public let length: Int

    public init(kind: ItemKind, mime: String, length: Int) {
        self.kind = kind
        self.mime = mime
        self.length = length
    }

    /// Encodes with a fixed key order and no spaces so the canonical vector is
    /// reproducible byte for byte.
    public func encoded() -> Data {
        Data("{\"type\":\"\(kind.rawValue)\",\"mime\":\"\(mime)\",\"length\":\(length)}".utf8)
    }

    public static func parse(_ data: Data) throws -> ItemHeader {
        guard data.count >= 2, data.count <= Limits.maxHeaderBytes else {
            throw TrayWireError.malformedHeader
        }
        guard let object = try? JSONSerialization.jsonObject(with: data),
              let dictionary = object as? [String: Any],
              dictionary.count == 3,
              let typeString = dictionary["type"] as? String,
              let mime = dictionary["mime"] as? String,
              let lengthNumber = dictionary["length"] as? NSNumber,
              CFGetTypeID(lengthNumber) == CFNumberGetTypeID()
        else {
            throw TrayWireError.malformedHeader
        }
        guard let kind = ItemKind(rawValue: typeString) else {
            throw TrayWireError.unsupportedType
        }
        let rawLength = lengthNumber.doubleValue
        guard rawLength >= 0,
              rawLength <= Double(Int.max),
              rawLength == rawLength.rounded()
        else {
            throw TrayWireError.malformedHeader
        }
        return ItemHeader(kind: kind, mime: mime, length: Int(rawLength))
    }

    /// Returns the protocol error code, or nil when the header and payload agree.
    public func validationCode(payloadCount: Int) -> String? {
        guard length == payloadCount else { return ProtocolCode.invalidPayload }
        switch kind {
        case .text:
            guard mime == ItemHeader.textMIMEType, payloadCount <= Limits.maxTextBytes else {
                return mime == ItemHeader.textMIMEType
                    ? ProtocolCode.invalidPayload
                    : ProtocolCode.unsupportedType
            }
        case .image:
            guard ItemHeader.imageMIMETypes.contains(mime) else {
                return ProtocolCode.unsupportedType
            }
            guard payloadCount <= Limits.maxImageBytes else {
                return ProtocolCode.invalidPayload
            }
        case .pair:
            guard mime == ItemHeader.textMIMEType else {
                return ProtocolCode.unsupportedType
            }
            guard payloadCount <= Limits.maxPairLabelBytes else {
                return ProtocolCode.invalidPayload
            }
        case .pull:
            guard mime == ItemHeader.textMIMEType else {
                return ProtocolCode.unsupportedType
            }
            guard payloadCount == 0 else {
                return ProtocolCode.invalidPayload
            }
        }
        return nil
    }
}

public enum ServerResponse: Equatable {
    case ok
    case error(String)

    public var encoded: Data {
        switch self {
        case .ok:
            return Data("{\"status\":\"ok\"}".utf8)
        case .error(let code):
            return Data("{\"status\":\"error\",\"code\":\"\(code)\"}".utf8)
        }
    }

    public static func parse(_ data: Data) throws -> ServerResponse {
        guard let object = try? JSONSerialization.jsonObject(with: data),
              let dictionary = object as? [String: Any],
              let status = dictionary["status"] as? String
        else {
            throw TrayWireError.badResponse
        }
        switch status {
        case "ok":
            guard dictionary.count == 1 else { throw TrayWireError.badResponse }
            return .ok
        case "error":
            guard dictionary.count == 2,
                  let code = dictionary["code"] as? String,
                  !code.isEmpty,
                  code.allSatisfy({ $0.isLowercase || $0.isNumber || $0 == "_" })
            else {
                throw TrayWireError.badResponse
            }
            return .error(code)
        default:
            throw TrayWireError.badResponse
        }
    }
}

public enum ClipboardError: Error {
    case unsupportedType
    case invalidPayload
    case clipboardFailed

    public var code: String {
        switch self {
        case .unsupportedType: return ProtocolCode.unsupportedType
        case .invalidPayload: return ProtocolCode.invalidPayload
        case .clipboardFailed: return ProtocolCode.clipboardFailed
        }
    }
}

public enum ReceivedItem: Equatable {
    case text(String)
    case image(Data, mime: String)
}

public protocol ClipboardSink: AnyObject {
    func write(_ item: ReceivedItem) throws
}

public protocol ClipboardSource: AnyObject {
    /// Returns the latest non-sensitive Mac clipboard item ready for the paired
    /// phone, or nil when nothing non-sensitive is available.
    func readLatest() throws -> ReceivedItem?
}

public enum PullResponse: Equatable {
    case text(String)
    case image(Data, mime: String)
    case empty
    case error(String)

    public var encodedPlaintext: Data {
        let header: Data
        let payload: Data
        switch self {
        case .text(let value):
            let data = Data(value.utf8)
            header = Data("{\"status\":\"ok\",\"type\":\"text\",\"mime\":\"text/plain\",\"length\":\(data.count)}".utf8)
            payload = data
        case .image(let data, let mime):
            header = Data("{\"status\":\"ok\",\"type\":\"image\",\"mime\":\"\(mime)\",\"length\":\(data.count)}".utf8)
            payload = data
        case .empty:
            header = Data("{\"status\":\"empty\"}".utf8)
            payload = Data()
        case .error(let code):
            header = Data("{\"status\":\"error\",\"code\":\"\(code)\"}".utf8)
            payload = Data()
        }
        return Bytes.be32(header.count) + header + payload
    }

    public static func parsePlaintext(_ plaintext: Data) throws -> PullResponse {
        guard plaintext.count >= 4,
              let headerLength = Bytes.readBE32(plaintext, at: 0),
              headerLength >= 2,
              headerLength <= Limits.maxHeaderBytes,
              plaintext.count >= 4 + headerLength
        else {
            throw TrayWireError.badResponse
        }
        let headerData = plaintext.slice(4, 4 + headerLength)
        let payload = plaintext.slice(4 + headerLength, plaintext.count)
        guard let object = try? JSONSerialization.jsonObject(with: headerData),
              let dictionary = object as? [String: Any],
              let status = dictionary["status"] as? String
        else {
            throw TrayWireError.badResponse
        }
        switch status {
        case "empty":
            guard dictionary.count == 1, payload.isEmpty else {
                throw TrayWireError.badResponse
            }
            return .empty
        case "error":
            guard dictionary.count == 2,
                  payload.isEmpty,
                  let code = dictionary["code"] as? String,
                  !code.isEmpty,
                  code.allSatisfy({ $0.isLowercase || $0.isNumber || $0 == "_" })
            else {
                throw TrayWireError.badResponse
            }
            return .error(code)
        case "ok":
            guard dictionary.count == 4,
                  let typeString = dictionary["type"] as? String,
                  let mime = dictionary["mime"] as? String,
                  let lengthNumber = dictionary["length"] as? NSNumber,
                  CFGetTypeID(lengthNumber) == CFNumberGetTypeID()
            else {
                throw TrayWireError.badResponse
            }
            let rawLength = lengthNumber.doubleValue
            guard rawLength >= 0,
                  rawLength <= Double(Int.max),
                  rawLength == rawLength.rounded(),
                  Int(rawLength) == payload.count
            else {
                throw TrayWireError.badResponse
            }
            switch typeString {
            case "text":
                guard mime == ItemHeader.textMIMEType,
                      payload.count <= Limits.maxTextBytes,
                      let text = String(data: payload, encoding: .utf8)
                else {
                    throw TrayWireError.badResponse
                }
                return .text(text)
            case "image":
                guard ItemHeader.imageMIMETypes.contains(mime),
                      payload.count <= Limits.maxImageBytes
                else {
                    throw TrayWireError.badResponse
                }
                return .image(payload, mime: mime)
            default:
                throw TrayWireError.badResponse
            }
        default:
            throw TrayWireError.badResponse
        }
    }
}

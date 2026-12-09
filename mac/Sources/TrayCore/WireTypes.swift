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

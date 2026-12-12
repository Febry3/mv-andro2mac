import Foundation
import Security

public enum MacStoreError: Error {
    case keychain(OSStatus)
}

public final class KeychainPairingStore: PairingStore, @unchecked Sendable {
    public let service: String
    public let account: String

    private struct Payload: Codable {
        let key: Data
        let pairingId: Data
        let label: String?
    }

    public init(
        service: String = "dev.febry.tray",
        account: String = "pairing-v1"
    ) {
        self.service = service
        self.account = account
    }

    private var baseQuery: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
    }

    public func load() -> StoredPairing? {
        var query = baseQuery
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var item: CFTypeRef?
        let status = SecItemCopyMatching(query as CFDictionary, &item)
        guard status == errSecSuccess, let data = item as? Data else { return nil }
        guard let payload = try? JSONDecoder().decode(Payload.self, from: data),
              payload.key.count == Limits.keyBytes,
              payload.pairingId.count == Limits.pairingIdBytes
        else {
            return nil
        }
        return StoredPairing(
            key: payload.key,
            pairingId: payload.pairingId,
            phoneLabel: payload.label
        )
    }

    public func save(_ pairing: StoredPairing) throws {
        let payload = Payload(
            key: pairing.key,
            pairingId: pairing.pairingId,
            label: pairing.phoneLabel
        )
        let data = try JSONEncoder().encode(payload)
        let attributes: [String: Any] = [
            kSecValueData as String: data,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            kSecAttrSynchronizable as String: false,
        ]
        let updateStatus = SecItemUpdate(baseQuery as CFDictionary, attributes as CFDictionary)
        if updateStatus == errSecItemNotFound {
            var item = baseQuery
            item.merge(attributes) { _, new in new }
            let addStatus = SecItemAdd(item as CFDictionary, nil)
            guard addStatus == errSecSuccess else {
                throw MacStoreError.keychain(addStatus)
            }
        } else if updateStatus != errSecSuccess {
            throw MacStoreError.keychain(updateStatus)
        }
    }

    public func delete() throws {
        let status = SecItemDelete(baseQuery as CFDictionary)
        guard status == errSecSuccess || status == errSecItemNotFound else {
            throw MacStoreError.keychain(status)
        }
    }
}

public enum MacIdentity {
    public static let defaultsKey = "tray.macId.v1"

    public static func load(defaults: UserDefaults = .standard) -> Data {
        if let encoded = defaults.string(forKey: defaultsKey),
           let data = Data(base64URL: encoded),
           data.count == 16 {
            return data
        }
        let data = Bytes.random(16)
        defaults.set(data.base64URLString, forKey: defaultsKey)
        return data
    }
}

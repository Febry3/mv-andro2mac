import Foundation
import Security
@testable import TrayCore
import XCTest

final class KeychainPairingStoreTests: XCTestCase {
    private let store = KeychainPairingStore(
        service: "dev.febry.tray.tests",
        account: "roundtrip"
    )

    override func setUp() {
        try? store.delete()
    }

    override func tearDown() {
        try? store.delete()
    }

    func testRoundTripAndReplace() throws {
        XCTAssertNil(store.load())
        let first = StoredPairing(
            key: Bytes.random(32),
            pairingId: Bytes.random(16),
            phoneLabel: "Pixel 10a"
        )
        try store.save(first)
        XCTAssertEqual(store.load(), first)
        // A fresh store instance models an app restart; Keychain survives it.
        XCTAssertEqual(
            KeychainPairingStore(service: store.service, account: store.account).load(),
            first
        )

        let second = StoredPairing(
            key: Bytes.random(32),
            pairingId: Bytes.random(16),
            phoneLabel: nil
        )
        try store.save(second)
        XCTAssertEqual(store.load(), second)

        try store.delete()
        XCTAssertNil(store.load())
    }

    func testItemIsThisDeviceOnly() throws {
        try store.save(StoredPairing(key: Bytes.random(32), pairingId: Bytes.random(16)))
        let query: [String: Any] = [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: store.service,
            kSecAttrAccount as String: store.account,
            kSecAttrAccessible as String: kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
            kSecAttrSynchronizable as String: false,
            kSecReturnData as String: true,
            kSecMatchLimit as String: kSecMatchLimitOne,
        ]
        var item: CFTypeRef?
        XCTAssertEqual(
            SecItemCopyMatching(query as CFDictionary, &item),
            errSecSuccess,
            "item is not stored as when-unlocked-this-device-only and non-synchronizing"
        )
    }
}

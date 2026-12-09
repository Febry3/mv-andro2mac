import Foundation
@testable import TrayCore
import XCTest

final class MacIdentityTests: XCTestCase {
    func testMacIdIsCreatedOnceAndPersists() throws {
        let suite = "dev.febry.tray.tests.identity.\(UUID().uuidString)"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }

        let first = MacIdentity.load(defaults: defaults)
        let second = MacIdentity.load(defaults: defaults)
        XCTAssertEqual(first.count, 16)
        XCTAssertEqual(first, second)
        XCTAssertEqual(
            defaults.string(forKey: MacIdentity.defaultsKey),
            first.base64URLString
        )
    }
}

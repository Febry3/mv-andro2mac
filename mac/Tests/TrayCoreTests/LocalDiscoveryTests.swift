import Foundation
@testable import TrayCore
import XCTest

final class LocalDiscoveryTests: XCTestCase {
    func testRequestMagicIsStrict() {
        XCTAssertTrue(LocalDiscovery.isRequest(Data(LocalDiscovery.request.utf8)))
        XCTAssertFalse(LocalDiscovery.isRequest(Data("TRAY-DISCOVER 2".utf8)))
        XCTAssertFalse(LocalDiscovery.isRequest(Data()))
        XCTAssertFalse(LocalDiscovery.isRequest(Data(repeating: 0x41, count: 200)))
    }

    func testResponseRoundTripAndValidation() throws {
        let macId = Data(hex: "26e5ab12cd34ef567890aabbccddeeff")!
        let response = LocalDiscovery.response(port: 54346, macId: macId)
        let parsed = try XCTUnwrap(LocalDiscovery.parseResponse(response))
        XCTAssertEqual(parsed.port, 54346)
        XCTAssertEqual(parsed.macId, macId)

        XCTAssertNil(LocalDiscovery.parseResponse(Data("TRAY-HERE 1 0 abc".utf8)))
        XCTAssertNil(LocalDiscovery.parseResponse(Data("TRAY-HERE 1 99999 abc".utf8)))
        XCTAssertNil(LocalDiscovery.parseResponse(Data("TRAY-HERE 1 54346 not-base64!!".utf8)))
        XCTAssertNil(LocalDiscovery.parseResponse(Data("TRAY-HERE 1 54346 AA".utf8)))
        XCTAssertNil(LocalDiscovery.parseResponse(Data("nope".utf8)))
    }

    func testServiceNameUsesMacIdPrefix() {
        let macId = Data(hex: "26e5ab12cd34ef567890aabbccddeeff")!
        XCTAssertEqual(LocalDiscovery.serviceName(macId: macId), "Tray-26e5")
    }
}

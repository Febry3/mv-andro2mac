import AppKit
@testable import TrayCore
import XCTest

final class NotchPlacementTests: XCTestCase {
    func testPlacesCollapsedExtensionBelowMenuBarAndCentered() {
        let screen = NSRect(x: 0, y: 0, width: 1512, height: 982)
        let frame = NotchPlacement.frame(
            screenFrame: screen,
            topInset: 32,
            size: NSSize(width: 128, height: 32)
        )
        XCTAssertEqual(frame.midX, screen.midX)
        XCTAssertEqual(frame.maxY, 950)
        XCTAssertEqual(frame.minY, 918)
        XCTAssertEqual(frame.width, 128)
        XCTAssertEqual(frame.height, 32)
    }

    func testExpandedExtensionStaysTopAnchored() {
        let screen = NSRect(x: 0, y: 0, width: 1512, height: 982)
        let frame = NotchPlacement.frame(
            screenFrame: screen,
            topInset: 32,
            size: NSSize(width: 360, height: 360)
        )
        XCTAssertEqual(frame.midX, screen.midX)
        XCTAssertEqual(frame.maxY, 950)
        XCTAssertEqual(frame.minY, 590)
    }

    func testFlatScreenUsesMenuBarInset() {
        let screen = NSRect(x: 0, y: 0, width: 1920, height: 1080)
        let frame = NotchPlacement.frame(
            screenFrame: screen,
            topInset: 24,
            size: NSSize(width: 128, height: 32)
        )
        XCTAssertEqual(frame.maxY, 1056)
        XCTAssertEqual(frame.minY, 1024)
        XCTAssertEqual(frame.midX, screen.midX)
    }

    func testClampsToNarrowScreen() {
        let screen = NSRect(x: 0, y: 0, width: 200, height: 900)
        let frame = NotchPlacement.frame(
            screenFrame: screen,
            topInset: 32,
            size: NSSize(width: 360, height: 360)
        )
        XCTAssertEqual(frame.minX, screen.minX + 6)
        XCTAssertEqual(frame.maxY, 868)
    }
}

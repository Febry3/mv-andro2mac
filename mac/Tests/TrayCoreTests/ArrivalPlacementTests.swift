import AppKit
@testable import TrayCore
import XCTest

final class ArrivalPlacementTests: XCTestCase {
    private let size = NSSize(width: 250, height: 66)

    func testNotchedScreenUsesNotchCentre() {
        let screen = NSRect(x: 0, y: 0, width: 1512, height: 982)
        let left = NSRect(x: 0, y: 950, width: 660, height: 32)
        let right = NSRect(x: 852, y: 950, width: 660, height: 32)
        let frame = ArrivalPlacement.frame(
            screenFrame: screen,
            safeTop: 32,
            leftArea: left,
            rightArea: right,
            size: size
        )
        XCTAssertEqual(frame.midX, (left.maxX + right.minX) / 2)
        XCTAssertEqual(frame.maxY, 982 - 32 - 6)
        XCTAssertTrue(screen.contains(frame))
    }

    func testScreenWithoutNotchFallsBackToTopCentre() {
        let screen = NSRect(x: 0, y: 0, width: 1920, height: 1080)
        let frame = ArrivalPlacement.frame(
            screenFrame: screen,
            safeTop: 0,
            leftArea: nil,
            rightArea: nil,
            size: size
        )
        XCTAssertEqual(frame.midX, screen.midX)
        XCTAssertEqual(frame.maxY, 1080 - 24 - 6)
        XCTAssertTrue(screen.contains(frame))
    }

    func testExternalDisplayWithOffsetStaysOnThatDisplay() {
        let screen = NSRect(x: 1512, y: 200, width: 2560, height: 1440)
        let frame = ArrivalPlacement.frame(
            screenFrame: screen,
            safeTop: 0,
            leftArea: nil,
            rightArea: nil,
            size: size
        )
        XCTAssertEqual(frame.midX, screen.midX)
        XCTAssertTrue(screen.contains(frame))
    }

    func testPlacementClampsAtNarrowScreenEdges() {
        let screen = NSRect(x: 0, y: 0, width: 220, height: 900)
        let farRight = NSRect(x: 150, y: 0, width: 70, height: 100)
        let frame = ArrivalPlacement.frame(
            screenFrame: screen,
            safeTop: 32,
            leftArea: NSRect(x: 0, y: 868, width: 50, height: 32),
            rightArea: farRight,
            size: size
        )
        XCTAssertGreaterThanOrEqual(frame.minX, screen.minX + 6)
        XCTAssertLessThanOrEqual(frame.maxX, screen.maxX - 6 + size.width)
    }
}

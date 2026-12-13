import Foundation
@testable import TrayCore
import XCTest

final class RecentItemsTests: XCTestCase {
    func testNewestFirstAndCapacity() {
        let store = RecentItemsStore(capacity: 3)
        for value in ["one", "two", "three", "four"] {
            store.add(.text(value))
        }
        XCTAssertEqual(store.count, 3)
        XCTAssertEqual(store.items.compactMap(\.text), ["four", "three", "two"])
    }

    func testDefaultStoreKeepsNewestTwenty() {
        let store = RecentItemsStore()
        for value in 1...25 {
            store.add(.text("\(value)"))
        }
        XCTAssertEqual(store.capacity, 20)
        XCTAssertEqual(store.count, 20)
        XCTAssertEqual(store.items.first?.text, "25")
        XCTAssertEqual(store.items.last?.text, "6")
    }

    func testClear() {
        let store = RecentItemsStore(capacity: 3)
        store.add(.text("one"))
        store.clear()
        XCTAssertEqual(store.count, 0)
        XCTAssertTrue(store.items.isEmpty)
    }

    func testRemoveByIDOnlyRemovesThatItem() {
        let store = RecentItemsStore(capacity: 5)
        let first = RecentItem.text("one")
        let second = RecentItem.text("two")
        let third = RecentItem.text("three")
        store.add(first)
        store.add(second)
        store.add(third)

        XCTAssertTrue(store.remove(id: second.id))
        XCTAssertEqual(store.items.map(\.id), [third.id, first.id])
        XCTAssertFalse(store.remove(id: UUID()))
    }

    func testTextPreviewCollapsesWhitespaceAndTruncates() {
        let value = "  hello\n\tworld   this is a longer line  "
        XCTAssertEqual(RecentItem.preview(of: value, limit: 12), "hello world…")
        XCTAssertEqual(RecentItem.preview(of: "short", limit: 12), "short")
    }

    func testImageItemKeepsPNGAndThumbnail() {
        let payload = Data([1, 2, 3, 4, 5])
        let thumbnail = Data([9, 8, 7])
        let item = RecentItem.image(png: payload, thumbnailPNG: thumbnail)
        XCTAssertEqual(item.kind, .image)
        XCTAssertEqual(item.imagePNG, payload)
        XCTAssertEqual(item.thumbnailPNG, thumbnail)
        XCTAssertEqual(item.payloadBytes, payload.count)
        XCTAssertNil(item.textPreview)
    }

    func testTotalByteCapDropsOldest() {
        let store = RecentItemsStore(capacity: 5, maxTotalBytes: 10)
        store.add(.text("12345"))
        store.add(.text("67890"))
        store.add(.text("abcde"))
        XCTAssertEqual(store.count, 2)
        XCTAssertEqual(store.items.compactMap(\.text), ["abcde", "67890"])
    }

    func testSingleOversizedItemIsKept() {
        let store = RecentItemsStore(capacity: 5, maxTotalBytes: 2)
        store.add(.text("oversized"))
        XCTAssertEqual(store.count, 1)
        XCTAssertEqual(store.items.first?.text, "oversized")
    }
}

import Foundation

public enum RecentContent: Equatable {
    case text(String)
    case image(Data)
}

/// One clipboard entry kept in memory for the notch gallery. Images store the
/// normalized PNG so the row can be dragged back out at full quality.
public struct RecentItem: Equatable, Identifiable {
    public let id: UUID
    public let content: RecentContent
    public let receivedAt: Date
    public let textPreview: String?
    public let thumbnailPNG: Data?

    public init(
        id: UUID = UUID(),
        content: RecentContent,
        receivedAt: Date = Date(),
        textPreview: String? = nil,
        thumbnailPNG: Data? = nil
    ) {
        self.id = id
        self.content = content
        self.receivedAt = receivedAt
        self.textPreview = textPreview
        self.thumbnailPNG = thumbnailPNG
    }

    public var kind: ItemKind {
        switch content {
        case .text: return .text
        case .image: return .image
        }
    }

    public var text: String? {
        if case .text(let value) = content { return value }
        return nil
    }

    public var imagePNG: Data? {
        if case .image(let png) = content { return png }
        return nil
    }

    public var payloadBytes: Int {
        switch content {
        case .text(let value): return value.utf8.count
        case .image(let png): return png.count
        }
    }

    public static func text(
        _ value: String,
        receivedAt: Date = Date()
    ) -> RecentItem {
        RecentItem(
            content: .text(value),
            receivedAt: receivedAt,
            textPreview: preview(of: value)
        )
    }

    public static func image(
        png: Data,
        thumbnailPNG: Data?,
        receivedAt: Date = Date()
    ) -> RecentItem {
        RecentItem(
            content: .image(png),
            receivedAt: receivedAt,
            thumbnailPNG: thumbnailPNG
        )
    }

    /// Collapses whitespace to one line and clamps the row preview.
    public static func preview(of value: String, limit: Int = 120) -> String {
        let collapsed = value
            .split(whereSeparator: { $0.isWhitespace })
            .joined(separator: " ")
        guard collapsed.count > limit else { return collapsed }
        let clipped = String(collapsed.prefix(limit))
            .trimmingCharacters(in: .whitespaces)
        return clipped + "…"
    }
}

/// Newest-first, bounded, thread-safe gallery. Memory only.
public final class RecentItemsStore: @unchecked Sendable {
    public static let defaultCapacity = 20

    private let lock = NSLock()
    private var storage: [RecentItem] = []
    public let capacity: Int
    public let maxTotalBytes: Int

    public init(capacity: Int = RecentItemsStore.defaultCapacity, maxTotalBytes: Int = 64 << 20) {
        precondition(capacity > 0, "capacity must be positive")
        precondition(maxTotalBytes > 0, "maxTotalBytes must be positive")
        self.capacity = capacity
        self.maxTotalBytes = maxTotalBytes
    }

    public var items: [RecentItem] {
        lock.lock()
        defer { lock.unlock() }
        return storage
    }

    public var count: Int {
        lock.lock()
        defer { lock.unlock() }
        return storage.count
    }

    public func add(_ item: RecentItem) {
        lock.lock()
        defer { lock.unlock() }
        storage.insert(item, at: 0)
        if storage.count > capacity {
            storage.removeLast(storage.count - capacity)
        }
        // Keep a single oversized item rather than dropping the newest arrival.
        while storage.count > 1,
              storage.reduce(0, { $0 + $1.payloadBytes }) > maxTotalBytes {
            storage.removeLast()
        }
    }

    public func clear() {
        lock.lock()
        defer { lock.unlock() }
        storage.removeAll()
    }

    /// Removes one gallery entry by ID. Returns false when it is already gone.
    @discardableResult
    public func remove(id: UUID) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        guard let index = storage.firstIndex(where: { $0.id == id }) else {
            return false
        }
        storage.remove(at: index)
        return true
    }
}

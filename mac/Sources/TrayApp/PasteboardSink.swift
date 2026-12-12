import AppKit
import TrayCore

final class PasteboardSink: ClipboardSink {
    private let pasteboard: NSPasteboard

    init(pasteboard: NSPasteboard = .general) {
        self.pasteboard = pasteboard
    }

    /// Normalizes an image before anything else sees it. Text passes through.
    func prepare(_ item: ReceivedItem) throws -> ReceivedItem {
        switch item {
        case .text:
            return item
        case .image(let data, let mime):
            let png = try ImageTranscoder.png(from: data, mime: mime)
            return .image(png, mime: "image/png")
        }
    }

    func writePrepared(_ item: ReceivedItem) throws {
        switch item {
        case .text(let text):
            pasteboard.prepareForNewContents(with: .currentHostOnly)
            guard pasteboard.setString(text, forType: .string) else {
                throw ClipboardError.clipboardFailed
            }
        case .image(let png, _):
            pasteboard.prepareForNewContents(with: .currentHostOnly)
            guard pasteboard.setData(png, forType: .png) else {
                throw ClipboardError.clipboardFailed
            }
            // Some apps prefer TIFF for pasted images. It is derived from the
            // already-clean PNG, so it carries no extra metadata.
            if let image = NSImage(data: png),
               let tiff = image.tiffRepresentation {
                pasteboard.setData(tiff, forType: .tiff)
            }
        }
    }

    func write(_ item: ReceivedItem) throws {
        try writePrepared(prepare(item))
    }
}

/// Writes the clipboard first, then hands the normalized item to the gallery.
final class TrayClipboardSink: ClipboardSink {
    private let pasteboard: PasteboardSink
    private let onPrepared: (ReceivedItem) -> Void

    init(
        pasteboard: PasteboardSink = PasteboardSink(),
        onPrepared: @escaping (ReceivedItem) -> Void
    ) {
        self.pasteboard = pasteboard
        self.onPrepared = onPrepared
    }

    func write(_ item: ReceivedItem) throws {
        let prepared = try pasteboard.prepare(item)
        try pasteboard.writePrepared(prepared)
        onPrepared(prepared)
    }
}

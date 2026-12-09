import AppKit
import TrayCore

final class PasteboardSink: ClipboardSink {
    private let pasteboard: NSPasteboard

    init(pasteboard: NSPasteboard = .general) {
        self.pasteboard = pasteboard
    }

    func write(_ item: ReceivedItem) throws {
        switch item {
        case .text(let text):
            pasteboard.prepareForNewContents(with: .currentHostOnly)
            guard pasteboard.setString(text, forType: .string) else {
                throw ClipboardError.clipboardFailed
            }
        case .image(let data, let mime):
            let png = try ImageTranscoder.png(from: data, mime: mime)
            pasteboard.prepareForNewContents(with: .currentHostOnly)
            guard pasteboard.setData(png, forType: .png) else {
                throw ClipboardError.clipboardFailed
            }
            // Some apps prefer TIFF for pasted images. It is derived from the
            // already-clean PNG, so it carries no extra metadata.
            if let image = NSImage(data: png), let tiff = image.tiffRepresentation {
                pasteboard.setData(tiff, forType: .tiff)
            }
        }
    }
}

final class ArrivalNotifyingSink: ClipboardSink {
    private let inner: ClipboardSink
    private let onArrival: (ItemKind) -> Void

    init(inner: ClipboardSink, onArrival: @escaping (ItemKind) -> Void) {
        self.inner = inner
        self.onArrival = onArrival
    }

    func write(_ item: ReceivedItem) throws {
        try inner.write(item)
        switch item {
        case .text:
            onArrival(.text)
        case .image:
            onArrival(.image)
        }
    }
}

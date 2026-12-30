import AppKit
import ImageIO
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

/// Reads the live Mac pasteboard for authenticated `pull` requests from the
/// paired Android phone. Password-manager items marked concealed or transient
/// are never served.
final class PasteboardSource: ClipboardSource, @unchecked Sendable {
    private let pasteboard: NSPasteboard
    private let maxImageSourceBytes = 32 << 20

    init(pasteboard: NSPasteboard = .general) {
        self.pasteboard = pasteboard
    }

    func readLatest() throws -> ReceivedItem? {
        if Thread.isMainThread {
            return try readOnMain()
        }
        return try DispatchQueue.main.sync {
            try readOnMain()
        }
    }

    private func readOnMain() throws -> ReceivedItem? {
        let types = pasteboard.types ?? []
        let concealed = types.contains(NSPasteboard.PasteboardType("org.nspasteboard.ConcealedType"))
            || types.contains(NSPasteboard.PasteboardType("org.nspasteboard.TransientType"))
        if concealed {
            return nil
        }

        if let text = pasteboard.string(forType: .string), !text.isEmpty {
            guard text.utf8.count <= Limits.maxTextBytes else {
                throw ClipboardError.invalidPayload
            }
            return .text(text)
        }

        let imageCandidates: [(NSPasteboard.PasteboardType, String)] = [
            (.png, "image/png"),
            (NSPasteboard.PasteboardType("public.jpeg"), "image/jpeg"),
            (NSPasteboard.PasteboardType("org.webmproject.webp"), "image/webp"),
            (NSPasteboard.PasteboardType("public.heic"), "image/heic"),
        ]

        for (type, mime) in imageCandidates {
            guard let data = pasteboard.data(forType: type),
                  data.count <= maxImageSourceBytes,
                  let png = try? ImageTranscoder.png(from: data, mime: mime) else {
                continue
            }
            guard png.count <= Limits.maxImageBytes else {
                throw ClipboardError.invalidPayload
            }
            return .image(png, mime: "image/png")
        }

        if let tiff = pasteboard.data(forType: .tiff),
           tiff.count <= maxImageSourceBytes,
           let png = png(fromTIFF: tiff) {
            guard png.count <= Limits.maxImageBytes else {
                throw ClipboardError.invalidPayload
            }
            return .image(png, mime: "image/png")
        }

        return nil
    }

    private func png(fromTIFF data: Data) -> Data? {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil)
                as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? Int,
              let height = properties[kCGImagePropertyPixelHeight] as? Int,
              width > 0,
              height > 0,
              width <= Limits.maxImagePixels / height,
              width * height <= Limits.maxImagePixels,
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil) else {
            return nil
        }
        let representation = NSBitmapImageRep(cgImage: image)
        return representation.representation(using: .png, properties: [:])
    }
}

import AppKit
import ImageIO
import TrayCore

/// Watches the Mac pasteboard for copies made in other apps. macOS does not
/// expose Cmd-C itself to other apps, so this observes pasteboard changes;
/// that also catches menu, context-menu and scripted copies.
@MainActor
final class ClipboardWatcher {
    private let pasteboard: NSPasteboard
    private var lastChangeCount: Int
    private var timer: Timer?

    private let maxTextBytes = 1 << 20
    private let maxImageSourceBytes = 32 << 20

    var onCopy: ((RecentItem) -> Void)?

    init(pasteboard: NSPasteboard = .general) {
        self.pasteboard = pasteboard
        self.lastChangeCount = pasteboard.changeCount
    }

    func start() {
        guard timer == nil else { return }
        let timer = Timer(timeInterval: 0.4, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.poll()
            }
        }
        RunLoop.main.add(timer, forMode: .common)
        self.timer = timer
    }

    func stop() {
        timer?.invalidate()
        timer = nil
    }

    /// Called after Tray writes an item to the pasteboard, so its own write is
    /// not captured as a local copy.
    func acknowledgeCurrentContents() {
        lastChangeCount = pasteboard.changeCount
    }

    private func poll() {
        let changeCount = pasteboard.changeCount
        guard changeCount != lastChangeCount else { return }
        lastChangeCount = changeCount
        guard let item = readItem() else { return }
        onCopy?(item)
    }

    private func readItem() -> RecentItem? {
        guard !isConcealedOrTransient else { return nil }

        if let text = pasteboard.string(forType: .string), !text.isEmpty {
            guard text.utf8.count <= maxTextBytes else { return nil }
            return .text(text)
        }

        return readImage()
    }

    /// Password managers and other sensitive apps mark their pasteboard items
    /// with these types. Never put those in the gallery.
    private var isConcealedOrTransient: Bool {
        let types = pasteboard.types ?? []
        return types.contains(NSPasteboard.PasteboardType("org.nspasteboard.ConcealedType"))
            || types.contains(NSPasteboard.PasteboardType("org.nspasteboard.TransientType"))
    }

    private func readImage() -> RecentItem? {
        let candidates: [(NSPasteboard.PasteboardType, String)] = [
            (.png, "image/png"),
            (NSPasteboard.PasteboardType("public.jpeg"), "image/jpeg"),
            (NSPasteboard.PasteboardType("org.webmproject.webp"), "image/webp"),
            (NSPasteboard.PasteboardType("public.heic"), "image/heic"),
        ]

        for (type, mime) in candidates {
            guard let data = pasteboard.data(forType: type),
                  data.count <= maxImageSourceBytes,
                  let png = try? ImageTranscoder.png(from: data, mime: mime) else {
                continue
            }
            return imageItem(png: png)
        }

        // Many apps only publish TIFF. Convert it to PNG after a dimension
        // preflight so a huge image cannot be decoded blindly.
        if let tiff = pasteboard.data(forType: .tiff),
           tiff.count <= maxImageSourceBytes,
           let png = png(fromTIFF: tiff) {
            return imageItem(png: png)
        }

        return nil
    }

    private func imageItem(png: Data) -> RecentItem {
        let thumbnail = try? ImageTranscoder.thumbnailPNG(from: png, mime: "image/png")
        return .image(png: png, thumbnailPNG: thumbnail)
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

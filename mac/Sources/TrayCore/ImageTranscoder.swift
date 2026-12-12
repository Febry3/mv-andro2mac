import CoreGraphics
import Foundation
import ImageIO
import UniformTypeIdentifiers

public enum ImageTranscoder {
    /// Preflights dimensions before a full decode, applies EXIF orientation and
    /// re-encodes to PNG with no metadata.
    public static func png(from data: Data, mime: String) throws -> Data {
        let (source, width, height) = try decodedSource(data, mime: mime)
        return try renderPNG(source: source, maxPixelSize: max(width, height))
    }

    /// A small PNG for the notch gallery. It uses the same validated,
    /// orientation-corrected source and carries no metadata either.
    public static func thumbnailPNG(
        from data: Data,
        mime: String,
        maxPixelSize: Int = 192
    ) throws -> Data {
        guard maxPixelSize > 0 else { throw ClipboardError.invalidPayload }
        let (source, _, _) = try decodedSource(data, mime: mime)
        return try renderPNG(source: source, maxPixelSize: maxPixelSize)
    }

    private static func decodedSource(
        _ data: Data,
        mime: String
    ) throws -> (CGImageSource, Int, Int) {
        guard ItemHeader.imageMIMETypes.contains(mime) else {
            throw ClipboardError.unsupportedType
        }
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              CGImageSourceGetCount(source) >= 1
        else {
            throw ClipboardError.invalidPayload
        }
        guard let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil)
            as? [CFString: Any],
            let widthNumber = properties[kCGImagePropertyPixelWidth] as? NSNumber,
            let heightNumber = properties[kCGImagePropertyPixelHeight] as? NSNumber
        else {
            throw ClipboardError.invalidPayload
        }
        let width = widthNumber.intValue
        let height = heightNumber.intValue
        guard width > 0, height > 0,
              width <= Limits.maxImagePixels / height,
              width * height <= Limits.maxImagePixels
        else {
            throw ClipboardError.invalidPayload
        }
        return (source, width, height)
    }

    private static func renderPNG(
        source: CGImageSource,
        maxPixelSize: Int
    ) throws -> Data {
        let options: [CFString: Any] = [
            kCGImageSourceCreateThumbnailFromImageAlways: true,
            kCGImageSourceCreateThumbnailWithTransform: true,
            kCGImageSourceCreateThumbnailFromImageIfAbsent: true,
            kCGImageSourceThumbnailMaxPixelSize: maxPixelSize,
            kCGImageSourceShouldCacheImmediately: true,
        ]
        guard let image = CGImageSourceCreateThumbnailAtIndex(
            source,
            0,
            options as CFDictionary
        ) else {
            throw ClipboardError.invalidPayload
        }

        let output = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(
            output,
            UTType.png.identifier as CFString,
            1,
            nil
        ) else {
            throw ClipboardError.clipboardFailed
        }
        // Deliberately no properties: metadata such as GPS and orientation is
        // stripped, because the pixels have already been transformed.
        CGImageDestinationAddImage(destination, image, nil)
        guard CGImageDestinationFinalize(destination) else {
            throw ClipboardError.clipboardFailed
        }
        return output as Data
    }
}

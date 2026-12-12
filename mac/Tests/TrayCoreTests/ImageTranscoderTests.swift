import CoreGraphics
import Foundation
import ImageIO
@testable import TrayCore
import UniformTypeIdentifiers
import XCTest

final class ImageTranscoderTests: XCTestCase {
    private func makeJPEG(
        width: Int = 2,
        height: Int = 1,
        orientation: Int = 6
    ) throws -> Data {
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        guard let context = CGContext(
            data: nil,
            width: width,
            height: height,
            bitsPerComponent: 8,
            bytesPerRow: 0,
            space: colorSpace,
            bitmapInfo: CGImageAlphaInfo.premultipliedLast.rawValue
        ) else {
            XCTFail("could not create context")
            return Data()
        }
        context.setFillColor(CGColor(red: 1, green: 0, blue: 0, alpha: 1))
        context.fill(CGRect(x: 0, y: 0, width: 1, height: 1))
        context.setFillColor(CGColor(red: 0, green: 0, blue: 1, alpha: 1))
        context.fill(CGRect(x: 1, y: 0, width: 1, height: 1))
        guard let image = context.makeImage() else {
            XCTFail("could not make image")
            return Data()
        }
        let output = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(
            output,
            UTType.jpeg.identifier as CFString,
            1,
            nil
        ) else {
            XCTFail("could not create destination")
            return Data()
        }
        let properties: [CFString: Any] = [
            kCGImagePropertyOrientation: orientation,
            kCGImagePropertyGPSDictionary: [
                kCGImagePropertyGPSLatitude: 52.0,
                kCGImagePropertyGPSLongitude: 13.0,
            ],
        ]
        CGImageDestinationAddImage(destination, image, properties as CFDictionary)
        guard CGImageDestinationFinalize(destination) else {
            XCTFail("could not finalize")
            return Data()
        }
        return output as Data
    }

    func testAppliesOrientationAndStripsMetadata() throws {
        let jpeg = try makeJPEG()
        let png = try ImageTranscoder.png(from: jpeg, mime: "image/jpeg")

        guard let source = CGImageSourceCreateWithData(png as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil)
                as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
              let height = properties[kCGImagePropertyPixelHeight] as? NSNumber
        else {
            return XCTFail("output is not readable")
        }
        XCTAssertEqual(width.intValue, 1)
        XCTAssertEqual(height.intValue, 2)
        XCTAssertNil(properties[kCGImagePropertyGPSDictionary])
        XCTAssertNil(properties[kCGImagePropertyOrientation])
        // ImageIO may emit an Exif block containing only pixel dimensions; that
        // is structural, not source metadata.
        if let exif = properties[kCGImagePropertyExifDictionary] as? [CFString: Any] {
            XCTAssertNil(exif[kCGImagePropertyExifDateTimeOriginal])
        }

        let type = CGImageSourceGetType(source)
        XCTAssertEqual(type as String?, UTType.png.identifier)
    }

    func testRejectsUnsupportedMIME() throws {
        let jpeg = try makeJPEG()
        XCTAssertThrowsError(try ImageTranscoder.png(from: jpeg, mime: "image/gif")) { error in
            XCTAssertEqual(error as? ClipboardError, .unsupportedType)
        }
    }

    func testHEICTranscodesToPNG() throws {
        let jpeg = try makeJPEG(width: 2, height: 2, orientation: 1)
        guard let source = CGImageSourceCreateWithData(jpeg as CFData, nil),
              let image = CGImageSourceCreateImageAtIndex(source, 0, nil)
        else {
            return XCTFail("could not decode the JPEG fixture")
        }
        let heic = NSMutableData()
        guard let destination = CGImageDestinationCreateWithData(
            heic,
            UTType.heic.identifier as CFString,
            1,
            nil
        ) else {
            return XCTFail("HEIC encoding unavailable")
        }
        CGImageDestinationAddImage(destination, image, nil)
        XCTAssertTrue(CGImageDestinationFinalize(destination))

        let png = try ImageTranscoder.png(from: heic as Data, mime: "image/heic")
        guard let output = CGImageSourceCreateWithData(png as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(output, 0, nil)
                as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
              let height = properties[kCGImagePropertyPixelHeight] as? NSNumber
        else {
            return XCTFail("HEIC output is not readable")
        }
        XCTAssertEqual(width.intValue, 2)
        XCTAssertEqual(height.intValue, 2)
    }

    func testRejectsGarbage() {
        XCTAssertThrowsError(try ImageTranscoder.png(from: Bytes.random(64), mime: "image/png")) { error in
            XCTAssertEqual(error as? ClipboardError, .invalidPayload)
        }
    }

    func testThumbnailFitsWithinRequestedSizeAndStripsMetadata() throws {
        let jpeg = try makeJPEG(width: 4, height: 2, orientation: 1)
        let png = try ImageTranscoder.thumbnailPNG(
            from: jpeg,
            mime: "image/jpeg",
            maxPixelSize: 2
        )
        guard let source = CGImageSourceCreateWithData(png as CFData, nil),
              let properties = CGImageSourceCopyPropertiesAtIndex(source, 0, nil)
                as? [CFString: Any],
              let width = properties[kCGImagePropertyPixelWidth] as? NSNumber,
              let height = properties[kCGImagePropertyPixelHeight] as? NSNumber
        else {
            return XCTFail("thumbnail is not readable")
        }
        XCTAssertGreaterThan(width.intValue, 0)
        XCTAssertGreaterThan(height.intValue, 0)
        XCTAssertLessThanOrEqual(width.intValue, 2)
        XCTAssertLessThanOrEqual(height.intValue, 2)
        XCTAssertNil(properties[kCGImagePropertyGPSDictionary])
        XCTAssertNil(properties[kCGImagePropertyOrientation])
    }
}

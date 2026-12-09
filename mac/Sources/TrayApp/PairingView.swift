import AppKit
import CoreImage
import CoreImage.CIFilterBuiltins
import SwiftUI
import TrayCore

enum QRCode {
    static func image(for string: String, scale: CGFloat = 10) -> NSImage? {
        let filter = CIFilter.qrCodeGenerator()
        filter.message = Data(string.utf8)
        filter.correctionLevel = "M"
        guard let output = filter.outputImage else { return nil }
        let transformed = output.transformed(
            by: CGAffineTransform(scaleX: scale, y: scale)
        )
        let context = CIContext()
        guard let cgImage = context.createCGImage(
            transformed,
            from: transformed.extent
        ) else {
            return nil
        }
        return NSImage(
            cgImage: cgImage,
            size: NSSize(
                width: transformed.extent.width,
                height: transformed.extent.height
            )
        )
    }
}

struct PairingView: View {
    @ObservedObject var state: AppState
    @Environment(\.dismissWindow) private var dismissWindow

    private var uri: String? {
        guard let offer = state.offer else { return nil }
        return PairingURI(
            macId: state.macId,
            pairingId: offer.pairingId,
            key: offer.key
        ).string
    }

    var body: some View {
        VStack(spacing: 16) {
            Text("Pair your phone")
                .font(.title3.weight(.semibold))
            Text("Open Tray on your phone, choose Pair, and scan this code.")
                .font(.callout)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)

            if let uri, let image = QRCode.image(for: uri) {
                Image(nsImage: image)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 240, height: 240)
                    .padding(10)
                    .background(.white)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            } else {
                ProgressView()
                    .frame(width: 240, height: 240)
            }

            if state.secondsRemaining > 0 {
                Text("Expires in \(state.secondsRemaining)s")
                    .font(.callout.monospacedDigit())
                    .foregroundStyle(.secondary)
            } else {
                Text("This code has expired. Close this window and choose Pair phone again.")
                    .font(.callout)
                    .foregroundStyle(.red)
                    .multilineTextAlignment(.center)
            }

            Text("The code works once. Closing this window discards it.")
                .font(.footnote)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)

            Button("Close") {
                state.closePairing()
                dismissWindow(id: "pair")
            }
            .keyboardShortcut(.cancelAction)
        }
        .padding(24)
        .frame(width: 360)
        .onAppear {
            state.ensureOffer()
        }
        .onDisappear {
            state.closePairing()
        }
    }
}

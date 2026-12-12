import AppKit
import QuartzCore
import SwiftUI
import TrayCore
import UniformTypeIdentifiers

enum NotchPage {
    case clipboard
    case pairing
}

@MainActor
final class NotchModel: ObservableObject {
    @Published var expanded = false
    @Published var page: NotchPage = .clipboard
    @Published var paired = false
    @Published var phoneLabel: String?
    @Published var recent: [RecentItem] = []
    @Published var highlightID: RecentItem.ID?
    @Published var pairingActive = false
    @Published var pairingURI: String?
    @Published var pairingSeconds = 0
    @Published var pairingExpired = false
    @Published var notchWidth: CGFloat = 0
    @Published var topStripHeight: CGFloat = 32

    var onPairingSelected: () -> Void = {}
    var onClipboardSelected: () -> Void = {}
    var onCancelPair: () -> Void = {}
    var onClear: () -> Void = {}
    var onUnpair: () -> Void = {}

    func select(_ page: NotchPage) {
        self.page = page
        switch page {
        case .clipboard: onClipboardSelected()
        case .pairing: onPairingSelected()
        }
    }
}

private enum NotchPalette {
    static let ink = Color(red: 0.96, green: 0.96, blue: 0.97)
    static let secondary = Color(red: 0.63, green: 0.63, blue: 0.65)
    static let tertiary = Color(red: 0.43, green: 0.43, blue: 0.45)
    static let raised = Color(red: 0.10, green: 0.10, blue: 0.11)
    static let row = Color(red: 0.055, green: 0.055, blue: 0.063)
    static let green = Color(red: 0.19, green: 0.82, blue: 0.35)
    static let blue = Color(red: 0.04, green: 0.52, blue: 1.0)
    static let line = Color.white.opacity(0.12)
}

private struct NotchShape: Shape {
    let bottomRadius: CGFloat

    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.maxY - bottomRadius))
        path.addQuadCurve(
            to: CGPoint(x: rect.maxX - bottomRadius, y: rect.maxY),
            control: CGPoint(x: rect.maxX, y: rect.maxY)
        )
        path.addLine(to: CGPoint(x: rect.minX + bottomRadius, y: rect.maxY))
        path.addQuadCurve(
            to: CGPoint(x: rect.minX, y: rect.maxY - bottomRadius),
            control: CGPoint(x: rect.minX, y: rect.maxY)
        )
        path.closeSubpath()
        return path
    }
}

@MainActor
struct NotchPanelView: View {
    @ObservedObject var model: NotchModel

    private var bottomRadius: CGFloat {
        model.expanded ? 22 : 17
    }

    var body: some View {
        VStack(spacing: 0) {
            topStrip
            if model.expanded {
                expandedContent
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(Color.black)
        .clipShape(NotchShape(bottomRadius: bottomRadius))
        .contentShape(Rectangle())
    }

    /// The bar that wraps the menu bar around the physical notch. The middle
    /// spacer is the camera cutout; content lives in the left and right wings.
    private var topStrip: some View {
        HStack(spacing: 0) {
            HStack(spacing: 6) {
                Circle()
                    .fill(model.paired ? NotchPalette.green : NotchPalette.tertiary)
                    .frame(width: 6, height: 6)
                Text("Tray")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(NotchPalette.ink)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.leading, 10)

            if model.notchWidth > 0 {
                Color.clear
                    .frame(width: model.notchWidth)
            }

            Text("\(model.recent.count)")
                .font(.system(size: 9, weight: .semibold).monospacedDigit())
                .foregroundStyle(NotchPalette.tertiary)
                .frame(maxWidth: .infinity, alignment: .trailing)
                .padding(.trailing, 10)
        }
        .frame(height: model.topStripHeight)
    }

    private var expandedContent: some View {
        VStack(spacing: 10) {
            tabs
            if model.page == .clipboard {
                clipboardPage
            } else {
                pairingPage
            }
        }
        .padding(.top, 8)
        .padding(.horizontal, 14)
        .padding(.bottom, 14)
    }

    private var tabs: some View {
        HStack(spacing: 4) {
            tab(.clipboard, icon: "list.bullet", label: "Clipboard")
            tab(.pairing, icon: "qrcode", label: "Pairing")
            Spacer(minLength: 4)
            HStack(spacing: 6) {
                Circle()
                    .fill(model.paired ? NotchPalette.green : NotchPalette.tertiary)
                    .frame(width: 6, height: 6)
                Text(model.paired ? "Paired" : "Not paired")
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(
                        model.paired ? NotchPalette.green : NotchPalette.tertiary
                    )
            }
            .fixedSize()
        }
    }

    private func tab(_ page: NotchPage, icon: String, label: String) -> some View {
        Button {
            model.select(page)
        } label: {
            HStack(spacing: 6) {
                Image(systemName: icon)
                    .font(.system(size: 13, weight: .medium))
                if model.page == page {
                    Text(label)
                        .font(.system(size: 11, weight: .semibold))
                }
            }
            .foregroundStyle(
                model.page == page ? NotchPalette.ink : NotchPalette.tertiary
            )
            .padding(.horizontal, 10)
            .frame(height: 30)
            .background(
                model.page == page ? NotchPalette.raised : Color.clear,
                in: Capsule()
            )
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }

    private var clipboardPage: some View {
        VStack(spacing: 10) {
            HStack {
                Text(model.phoneLabel.map { "Paired with \($0)" } ?? "Not paired")
                    .font(.system(size: 9))
                    .foregroundStyle(NotchPalette.tertiary)
                    .lineLimit(1)
                Spacer(minLength: 8)
                Text("\(model.recent.count) of 12")
                    .font(.system(size: 9).monospacedDigit())
                    .foregroundStyle(NotchPalette.tertiary)
            }

            if model.recent.isEmpty {
                Text("Your last 12 copied items will appear here.")
                    .font(.system(size: 11))
                    .foregroundStyle(NotchPalette.tertiary)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ScrollView(.vertical, showsIndicators: false) {
                    LazyVStack(spacing: 6) {
                        ForEach(model.recent) { item in
                            row(for: item)
                        }
                    }
                    .padding(.trailing, 5)
                }
                .frame(maxHeight: .infinity)
            }

            HStack(spacing: 6) {
                notchButton("Clear", disabled: model.recent.isEmpty) {
                    model.onClear()
                }
                notchButton("Unpair", disabled: !model.paired) {
                    model.onUnpair()
                }
            }
        }
        .frame(maxHeight: .infinity)
    }

    private func row(for item: RecentItem) -> some View {
        HStack(spacing: 9) {
            thumbnail(for: item)
            VStack(alignment: .leading, spacing: 1) {
                Text(title(for: item))
                    .font(.system(size: 11, weight: .medium))
                    .foregroundStyle(NotchPalette.ink)
                    .lineLimit(1)
                meta(for: item)
            }
            Spacer(minLength: 0)
            Image(systemName: "line.3.horizontal")
                .font(.system(size: 9, weight: .medium))
                .foregroundStyle(NotchPalette.tertiary)
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 7)
        .background(
            model.highlightID == item.id
                ? NotchPalette.blue.opacity(0.14)
                : NotchPalette.row,
            in: RoundedRectangle(cornerRadius: 11)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 11)
                .stroke(
                    model.highlightID == item.id
                        ? NotchPalette.blue.opacity(0.5)
                        : Color.clear,
                    lineWidth: 1
                )
        )
        .onDrag { dragProvider(for: item) }
    }

    @ViewBuilder
    private func thumbnail(for item: RecentItem) -> some View {
        if item.kind == .image,
           let data = item.thumbnailPNG,
           let image = NSImage(data: data) {
            Image(nsImage: image)
                .resizable()
                .scaledToFill()
                .frame(width: 30, height: 30)
                .clipShape(RoundedRectangle(cornerRadius: 8))
        } else {
            ZStack {
                RoundedRectangle(cornerRadius: 8)
                    .fill(NotchPalette.raised)
                Image(systemName: "text.alignleft")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(NotchPalette.secondary)
            }
            .frame(width: 30, height: 30)
        }
    }

    private func title(for item: RecentItem) -> String {
        if let preview = item.textPreview, !preview.isEmpty {
            return preview
        }
        return item.kind == .image ? "Screenshot" : "Text"
    }

    private func meta(for item: RecentItem) -> Text {
        let kind = item.kind == .image ? "Image" : "Text"
        return (Text("\(kind) · ") + Text(item.receivedAt, style: .relative))
            .font(.system(size: 9))
            .foregroundColor(NotchPalette.tertiary)
    }

    private func dragProvider(for item: RecentItem) -> NSItemProvider {
        if let text = item.text {
            return NSItemProvider(object: text as NSString)
        }
        if let png = item.imagePNG {
            return NSItemProvider(
                item: png as NSData,
                typeIdentifier: UTType.png.identifier
            )
        }
        return NSItemProvider()
    }

    private var pairingPage: some View {
        VStack(spacing: 10) {
            Text("Pair your phone")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(NotchPalette.ink)
            Text("Scan with Tray on Android")
                .font(.system(size: 10))
                .foregroundStyle(NotchPalette.secondary)

            if let uri = model.pairingURI {
                NotchQRCode(uri: uri)
            } else {
                ProgressView()
                    .frame(width: 166, height: 166)
            }

            Text(
                model.pairingExpired
                    ? "This code has expired."
                    : "Expires in \(formatted(model.pairingSeconds))"
            )
            .font(.system(size: 10).monospacedDigit())
            .foregroundStyle(
                model.pairingExpired ? Color.red : NotchPalette.secondary
            )

            notchButton("Cancel") {
                model.onCancelPair()
            }
            .frame(width: 140)
        }
        .frame(maxHeight: .infinity)
    }

    private func formatted(_ seconds: Int) -> String {
        String(format: "%02d:%02d", max(0, seconds) / 60, max(0, seconds) % 60)
    }

    private func notchButton(
        _ title: String,
        disabled: Bool = false,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(
                    NotchPalette.ink.opacity(disabled ? 0.35 : 1)
                )
                .frame(maxWidth: .infinity)
                .frame(height: 30)
                .background(NotchPalette.raised, in: Capsule())
        }
        .buttonStyle(.plain)
        .disabled(disabled)
    }
}

private struct WrapBarView: View {
    var body: some View {
        Capsule()
            .fill(Color.black)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

@MainActor
private struct NotchQRCode: View {
    let uri: String
    @State private var image: NSImage?

    var body: some View {
        Group {
            if let image {
                Image(nsImage: image)
                    .interpolation(.none)
                    .resizable()
                    .frame(width: 150, height: 150)
                    .padding(8)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            } else {
                ProgressView()
                    .frame(width: 166, height: 166)
            }
        }
        .onAppear {
            image = QRCode.image(for: uri, scale: 6)
        }
        .onChange(of: uri) { _, newValue in
            image = QRCode.image(for: newValue, scale: 6)
        }
    }
}

private final class NotchPanel: NSPanel {
    override var canBecomeKey: Bool { false }
    override var canBecomeMain: Bool { false }
}

@MainActor
final class NotchPanelController {
    private let model: NotchModel
    private var panel: NotchPanel?
    private var wrapPanel: NotchPanel?
    private var pinned = false
    private var holdOpen = false
    private var outsideTicks = 0
    private var presenting = false
    private var hiding = false
    private var visibilityToken = 0
    private var mouseTimer: Timer?
    private var holdWork: DispatchWorkItem?
    private var highlightWork: DispatchWorkItem?
    private var screenObserver: NSObjectProtocol?

    private var collapsedSize: NSSize {
        NSSize(
            width: model.notchWidth > 0 ? model.notchWidth : 128,
            height: model.topStripHeight
        )
    }

    private var expandedSize: NSSize {
        NSSize(
            width: max(360, model.notchWidth + 160),
            height: model.topStripHeight + 360
        )
    }

    init(model: NotchModel) {
        self.model = model
    }

    func start() {
        guard panel == nil, let screen = targetScreen else { return }
        model.notchWidth = notchWidth(for: screen)
        model.topStripHeight = menuBarHeight(for: screen)
        let frame = panelFrame(size: collapsedSize)
        let panel = NotchPanel(
            contentRect: frame,
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.level = .statusBar
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.ignoresMouseEvents = false
        panel.acceptsMouseMovedEvents = true
        panel.hidesOnDeactivate = false
        panel.isReleasedWhenClosed = false
        panel.becomesKeyOnlyIfNeeded = true
        panel.animationBehavior = .none
        panel.collectionBehavior = [
            .canJoinAllSpaces,
            .fullScreenAuxiliary,
            .stationary,
            .ignoresCycle,
        ]

        let hosting = NSHostingView(rootView: NotchPanelView(model: model))
        hosting.frame = NSRect(origin: .zero, size: frame.size)
        hosting.autoresizingMask = [.width, .height]
        hosting.sizingOptions = []
        panel.contentView = hosting
        panel.setFrame(frame, display: true)
        self.panel = panel
        createWrapPanel()
        startMouseTracking()
        screenObserver = NotificationCenter.default.addObserver(
            forName: NSApplication.didChangeScreenParametersNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                self?.reposition()
            }
        }
    }

    private func reposition() {
        guard let screen = targetScreen, let panel else { return }
        model.notchWidth = notchWidth(for: screen)
        model.topStripHeight = menuBarHeight(for: screen)
        wrapPanel?.setFrame(wrapFrame(), display: true)
        panel.setFrame(
            panelFrame(size: model.expanded ? expandedSize : collapsedSize),
            display: model.expanded
        )
    }

    private func createWrapPanel() {
        let frame = wrapFrame()
        let wrap = NotchPanel(
            contentRect: frame,
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        wrap.level = .statusBar
        wrap.isOpaque = false
        wrap.backgroundColor = .clear
        wrap.hasShadow = false
        wrap.ignoresMouseEvents = true
        wrap.hidesOnDeactivate = false
        wrap.isReleasedWhenClosed = false
        wrap.becomesKeyOnlyIfNeeded = true
        wrap.animationBehavior = .none
        wrap.collectionBehavior = [
            .canJoinAllSpaces,
            .fullScreenAuxiliary,
            .stationary,
            .ignoresCycle,
        ]

        let hosting = NSHostingView(rootView: WrapBarView())
        hosting.frame = NSRect(origin: .zero, size: frame.size)
        hosting.autoresizingMask = [.width, .height]
        hosting.sizingOptions = []
        wrap.contentView = hosting
        wrap.setFrame(frame, display: true)
        wrap.orderFrontRegardless()
        self.wrapPanel = wrap
    }

    func setPinned(_ pinned: Bool) {
        self.pinned = pinned
        if pinned {
            holdOpen = false
            present()
        }
    }

    func arrive(_ item: RecentItem) {
        holdOpen = true
        holdWork?.cancel()
        let hold = DispatchWorkItem { [weak self] in
            self?.holdOpen = false
        }
        holdWork = hold
        DispatchQueue.main.asyncAfter(deadline: .now() + 3, execute: hold)

        model.highlightID = item.id
        present()

        highlightWork?.cancel()
        let highlight = DispatchWorkItem { [weak self] in
            self?.model.highlightID = nil
        }
        highlightWork = highlight
        DispatchQueue.main.asyncAfter(deadline: .now() + 2.5, execute: highlight)
    }

    private func startMouseTracking() {
        mouseTimer?.invalidate()
        let timer = Timer(timeInterval: 1.0 / 120.0, repeats: true) { [weak self] _ in
            Task { @MainActor in
                self?.pollMouse()
            }
        }
        RunLoop.main.add(timer, forMode: .common)
        mouseTimer = timer
    }

    private func pollMouse() {
        guard let panel else { return }
        let mouse = NSEvent.mouseLocation

        if presenting {
            if hiding {
                if panel.frame.insetBy(dx: -6, dy: -6).contains(mouse) {
                    present()
                }
                return
            }
            if pinned || holdOpen {
                outsideTicks = 0
                return
            }
            if panel.frame.insetBy(dx: -6, dy: -6).contains(mouse) {
                outsideTicks = 0
            } else {
                outsideTicks += 1
                if outsideTicks >= 30 { // 250 ms at 120 Hz
                    outsideTicks = 0
                    dismiss()
                }
            }
        } else {
            outsideTicks = 0
            guard !pinned, hoverZone.contains(mouse) else { return }
            present()
        }
    }

    private var hoverZone: NSRect {
        guard let screen = targetScreen else { return .zero }
        let width = collapsedSize.width
        let height = model.topStripHeight + 16
        return NSRect(
            x: screen.frame.midX - width / 2,
            y: screen.frame.maxY - height,
            width: width,
            height: height
        )
    }

    private func present() {
        guard let panel else { return }
        visibilityToken += 1
        hiding = false
        outsideTicks = 0
        model.expanded = true

        let target = panelFrame(size: expandedSize)
        if !presenting {
            panel.alphaValue = 0
            panel.setFrame(target, display: false)
            panel.orderFrontRegardless()
            presenting = true
        } else {
            panel.setFrame(target, display: true)
        }

        NSAnimationContext.runAnimationGroup { context in
            context.duration = 0.14
            context.timingFunction = CAMediaTimingFunction(name: .easeOut)
            panel.animator().alphaValue = 1
        }
    }

    private func dismiss() {
        guard let panel, presenting, !hiding else { return }
        visibilityToken += 1
        let token = visibilityToken
        hiding = true

        NSAnimationContext.runAnimationGroup { context in
            context.duration = 0.12
            context.timingFunction = CAMediaTimingFunction(name: .easeIn)
            panel.animator().alphaValue = 0
        } completionHandler: { [weak self] in
            Task { @MainActor in
                guard let self, self.visibilityToken == token else { return }
                self.panel?.orderOut(nil)
                self.presenting = false
                self.hiding = false
                self.model.expanded = false
                self.model.highlightID = nil
            }
        }
    }

    private func wrapFrame() -> NSRect {
        let bar = panelFrame(size: collapsedSize)
        let width = min(bar.width, 120)
        return NSRect(
            x: bar.midX - width / 2,
            y: bar.minY - 2,
            width: width,
            height: 2
        )
    }

    private func panelFrame(size: NSSize) -> NSRect {
        guard let screen = targetScreen else {
            return NSRect(origin: .zero, size: size)
        }
        // Top edge of the screen so the strip wraps the menu bar. The physical
        // notch occupies the center spacer; content stays in the wings.
        return NotchPlacement.frame(
            screenFrame: screen.frame,
            topInset: 0,
            size: size
        )
    }

    private func menuBarHeight(for screen: NSScreen) -> CGFloat {
        max(screen.safeAreaInsets.top, NSStatusBar.system.thickness)
    }

    private func notchWidth(for screen: NSScreen) -> CGFloat {
        guard let left = screen.auxiliaryTopLeftArea,
              let right = screen.auxiliaryTopRightArea,
              right.minX > left.maxX
        else { return 0 }
        return right.minX - left.maxX
    }

    private var targetScreen: NSScreen? {
        NSScreen.screens.first(where: { $0.frame.origin == .zero })
            ?? NSScreen.main
            ?? NSScreen.screens.first
    }

    deinit {
        if let screenObserver {
            NotificationCenter.default.removeObserver(screenObserver)
        }
    }
}

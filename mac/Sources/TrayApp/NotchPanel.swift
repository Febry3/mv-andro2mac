import AppKit
import SwiftUI
import TrayCore
import UniformTypeIdentifiers

enum NotchPage {
    case clipboard
    case system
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
    @Published var stats: StatsSample?
    @Published var notchWidth: CGFloat = 0
    @Published var topStripHeight: CGFloat = 32

    var collapsedWidth: CGFloat {
        notchWidth > 0 ? notchWidth : 128
    }

    var expandedWidth: CGFloat {
        max(360, notchWidth + 160)
    }

    var expandedHeight: CGFloat {
        topStripHeight + 300
    }

    var onPairingSelected: () -> Void = {}
    var onClipboardSelected: () -> Void = {}
    var onSystemSelected: () -> Void = {}
    var onCopyItem: (RecentItem) -> Void = { _ in }
    var onDeleteItem: (RecentItem) -> Void = { _ in }
    var onCancelPair: () -> Void = {}
    var onClear: () -> Void = {}
    var onUnpair: () -> Void = {}

    func select(_ page: NotchPage) {
        self.page = page
        switch page {
        case .clipboard: onClipboardSelected()
        case .system: onSystemSelected()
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
    let onHover: (Bool) -> Void

    private var bottomRadius: CGFloat {
        model.expanded ? 22 : 17
    }

    private var containerWidth: CGFloat {
        model.expanded ? model.expandedWidth : model.collapsedWidth
    }

    private var containerHeight: CGFloat {
        model.expanded ? model.expandedHeight : model.topStripHeight
    }

    private var notchAnimation: Animation {
        model.expanded
            ? .spring(response: 0.4, dampingFraction: 0.82, blendDuration: 0)
            : .spring(response: 0.2, dampingFraction: 1.0, blendDuration: 0)
    }

    /// Text labels disappear before the shape finishes retracting, so they are
    /// never seen being slowly clipped in half.
    private var contentAnimation: Animation {
        model.expanded
            ? .easeOut(duration: 0.12).delay(0.06)
            : .easeIn(duration: 0.06)
    }

    var body: some View {
        ZStack(alignment: .top) {
            VStack(spacing: 0) {
                topStrip
                expandedContent
            }
            .opacity(model.expanded ? 1 : 0)
            .animation(contentAnimation, value: model.expanded)
            .frame(width: containerWidth, height: containerHeight, alignment: .top)
            .clipped()
            .background(Color.black)
            .clipShape(NotchShape(bottomRadius: bottomRadius))
            .compositingGroup()
            .animation(notchAnimation, value: model.expanded)
            .contentShape(Rectangle())
            .onHover(perform: onHover)
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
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

            Spacer(minLength: 0)
        }
        .frame(height: model.topStripHeight)
    }

    private var expandedContent: some View {
        VStack(spacing: 10) {
            tabs
            switch model.page {
            case .clipboard:
                clipboardPage
            case .system:
                systemPage
            case .pairing:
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
            tab(.system, icon: "gauge.with.dots.needle.bottom.50percent", label: "System")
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
                Text("\(model.recent.count) of \(RecentItemsStore.defaultCapacity)")
                    .font(.system(size: 9).monospacedDigit())
                    .foregroundStyle(NotchPalette.tertiary)
            }

            if model.recent.isEmpty {
                Text("Your last \(RecentItemsStore.defaultCapacity) copied items will appear here.")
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
            Button {
                model.onCopyItem(item)
            } label: {
                HStack(spacing: 9) {
                    thumbnail(for: item)
                    VStack(alignment: .leading, spacing: 1) {
                        Text(title(for: item))
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(NotchPalette.ink)
                            .lineLimit(1)
                        meta(for: item)
                    }
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .help("Copy this item, then paste with ⌘V")
            .accessibilityLabel("Copy \(title(for: item))")

            Spacer(minLength: 0)

            HStack(spacing: 2) {
                rowAction(
                    systemName: "square.on.square",
                    label: "Copy",
                    tint: NotchPalette.secondary
                ) {
                    model.onCopyItem(item)
                }
                rowAction(
                    systemName: "trash",
                    label: "Delete",
                    tint: Color.red.opacity(0.85)
                ) {
                    model.onDeleteItem(item)
                }
            }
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
        .help("Copy this item, then paste with ⌘V")
    }

    private func rowAction(
        systemName: String,
        label: String,
        tint: Color,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .font(.system(size: 11, weight: .semibold))
                .frame(width: 22, height: 22)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .foregroundStyle(tint)
        .help(label)
        .accessibilityLabel(label)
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

    private var systemPage: some View {
        VStack(spacing: 8) {
            if let stats = model.stats {
                HStack(spacing: 8) {
                    statCard(
                        title: "CPU",
                        value: "\(stats.cpuPercent)%",
                        detail: "All cores",
                        fraction: stats.cpuUsage,
                        tint: NotchPalette.green
                    )
                    statCard(
                        title: "Memory",
                        value: "\(stats.memoryPercent)%",
                        detail: "\(stats.memoryUsedText) of \(stats.memoryTotalText)",
                        fraction: Double(stats.memoryPercent) / 100,
                        tint: NotchPalette.blue
                    )
                }

                networkCard(stats)

                if let battery = stats.battery {
                    HStack(spacing: 8) {
                        diskCard(stats)
                        batteryCard(battery)
                    }
                } else {
                    diskCard(stats)
                }

                Spacer(minLength: 0)

                Text("Updated every 2 seconds · read locally")
                    .font(.system(size: 9))
                    .foregroundStyle(NotchPalette.tertiary)
            } else {
                Spacer()
                ProgressView()
                    .controlSize(.small)
                Text("Reading system stats…")
                    .font(.system(size: 10))
                    .foregroundStyle(NotchPalette.tertiary)
                Spacer()
            }
        }
        .frame(maxHeight: .infinity)
    }

    private func diskCard(_ stats: StatsSample) -> some View {
        statCard(
            title: "Disk",
            value: "\(stats.diskPercent)%",
            detail: "\(stats.diskUsedText) used of \(stats.diskTotalText)",
            fraction: Double(stats.diskPercent) / 100,
            tint: NotchPalette.blue
        )
    }

    private func batteryCard(_ battery: BatteryReading) -> some View {
        let tint = battery.percentage <= 20 && !battery.isCharging
            ? Color.red
            : NotchPalette.green
        return statCard(
            title: "Battery",
            value: "\(battery.percentage)%",
            detail: battery.isCharging
                ? "Charging"
                : (battery.isOnPower ? "Plugged in" : "On battery"),
            fraction: Double(battery.percentage) / 100,
            tint: tint
        )
    }

    private func statCard(
        title: String,
        value: String,
        detail: String,
        fraction: Double,
        tint: Color
    ) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                Text(title)
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(NotchPalette.secondary)
                Spacer(minLength: 0)
                Text(value)
                    .font(.system(size: 13, weight: .semibold).monospacedDigit())
                    .foregroundStyle(NotchPalette.ink)
            }
            meter(fraction: fraction, tint: tint)
            Text(detail)
                .font(.system(size: 9))
                .foregroundStyle(NotchPalette.tertiary)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(NotchPalette.row, in: RoundedRectangle(cornerRadius: 11))
    }

    private func networkCard(_ stats: StatsSample) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "network")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(NotchPalette.green)
            Text("Network")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(NotchPalette.secondary)
            Spacer(minLength: 4)
            HStack(spacing: 4) {
                Image(systemName: "arrow.down")
                Text(stats.networkInText)
            }
            .font(.system(size: 10, weight: .medium).monospacedDigit())
            .foregroundStyle(NotchPalette.ink)
            HStack(spacing: 4) {
                Image(systemName: "arrow.up")
                Text(stats.networkOutText)
            }
            .font(.system(size: 10, weight: .medium).monospacedDigit())
            .foregroundStyle(NotchPalette.secondary)
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 9)
        .background(NotchPalette.row, in: RoundedRectangle(cornerRadius: 11))
    }

    private func meter(fraction: Double, tint: Color) -> some View {
        GeometryReader { geometry in
            ZStack(alignment: .leading) {
                Capsule()
                    .fill(NotchPalette.raised)
                Capsule()
                    .fill(tint)
                    .frame(
                        width: max(
                            2,
                            geometry.size.width * min(max(fraction, 0), 1)
                        )
                    )
            }
        }
        .frame(height: 4)
    }

    @ViewBuilder
    private var pairingPage: some View {
        if model.paired {
            connectedPairingPage
        } else {
            pairingOfferPage
        }
    }

    private var connectedPairingPage: some View {
        VStack(spacing: 10) {
            Text("Phone connected")
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(NotchPalette.ink)
            PhoneMacLinkView(active: model.expanded)
                .frame(width: 210, height: 32)
            Text(model.phoneLabel ?? "Your phone")
                .font(.system(size: 10))
                .foregroundStyle(NotchPalette.secondary)
                .lineLimit(1)
        }
        .frame(maxHeight: .infinity)
    }

    private var pairingOfferPage: some View {
        VStack(spacing: 6) {
            ScrollView(.vertical, showsIndicators: false) {
                VStack(spacing: 6) {
                    PhoneMacLinkView(active: model.expanded)
                        .frame(width: 210, height: 32)

                    if let uri = model.pairingURI {
                        NotchQRCode(uri: uri)
                    } else {
                        ProgressView()
                            .frame(width: 160, height: 160)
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
                }
                .frame(maxWidth: .infinity)
            }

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
                    .frame(width: 144, height: 144)
                    .padding(8)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 12))
            } else {
                ProgressView()
                    .frame(width: 160, height: 160)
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
    private var pinned = false
    private var holdOpen = false
    private var expanded = false
    private var hovered = false
    private var intentWork: DispatchWorkItem?
    private var closeWork: DispatchWorkItem?
    private var holdWork: DispatchWorkItem?
    private var highlightWork: DispatchWorkItem?
    private var screenObserver: NSObjectProtocol?
    private var clickMonitor: Any?
    private var activationObserver: NSObjectProtocol?
    private var collapseToken = 0

    private var collapsedSize: NSSize {
        NSSize(width: model.collapsedWidth, height: model.topStripHeight)
    }

    private var expandedSize: NSSize {
        NSSize(width: model.expandedWidth, height: model.expandedHeight)
    }

    init(model: NotchModel) {
        self.model = model
    }

    func start() {
        guard panel == nil, let screen = targetScreen else { return }
        model.notchWidth = notchWidth(for: screen)
        model.topStripHeight = menuBarHeight(for: screen)
        let hasNotch = model.notchWidth > 0
        let frame = panelFrame(size: collapsedSize)
        let panel = NotchPanel(
            contentRect: frame,
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        // Sit above the menu bar so the window itself receives hover in the
        // notch strip. This is the same level boring.notch uses.
        panel.level = NSWindow.Level(
            rawValue: NSWindow.Level.mainMenu.rawValue + 3
        )
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = false
        panel.ignoresMouseEvents = !hasNotch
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

        let hosting = NSHostingView(
            rootView: NotchPanelView(
                model: model,
                onHover: { [weak self] hovering in
                    self?.handleHover(hovering)
                }
            )
        )
        hosting.frame = NSRect(origin: .zero, size: frame.size)
        hosting.autoresizingMask = [.width, .height]
        hosting.sizingOptions = []
        panel.contentView = hosting
        panel.setFrame(frame, display: hasNotch)
        // On Macs with a physical notch, keep the invisible hover target over
        // the camera cutout. Without a notch, stay ordered out at rest so we
        // never swallow menu-bar clicks, and appear on arrival or menu toggle.
        if hasNotch {
            panel.orderFrontRegardless()
        }
        self.panel = panel
        startOutsideClickMonitoring()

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

    func toggle() {
        if expanded {
            pinned = false
            dismiss()
        } else {
            model.page = .clipboard
            present()
        }
    }

    private func reposition() {
        guard let screen = targetScreen, let panel else { return }
        model.notchWidth = notchWidth(for: screen)
        model.topStripHeight = menuBarHeight(for: screen)
        let hasNotch = model.notchWidth > 0
        panel.setFrame(
            panelFrame(size: expanded ? expandedSize : collapsedSize),
            display: expanded
        )
        if !expanded {
            panel.ignoresMouseEvents = !hasNotch
            if hasNotch {
                panel.orderFrontRegardless()
            } else {
                panel.orderOut(nil)
            }
        }
    }


    func setPinned(_ pinned: Bool) {
        self.pinned = pinned
        if pinned {
            holdOpen = false
            present()
        } else if !hovered {
            scheduleDismiss(after: 0)
        }
    }

    func arrive(_ item: RecentItem) {
        holdOpen = true
        holdWork?.cancel()
        let hold = DispatchWorkItem { [weak self] in
            guard let self else { return }
            self.holdOpen = false
            if !self.hovered && !self.pinned {
                self.scheduleDismiss(after: 0)
            }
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

    private func startOutsideClickMonitoring() {
        // Clicks that land in another app do not reach the panel, so watch for
        // them globally and dismiss. The panel is non-activating, so focus
        // notifications are not enough on their own.
        clickMonitor = NSEvent.addGlobalMonitorForEvents(
            matching: [.leftMouseDown, .rightMouseDown]
        ) { [weak self] _ in
            Task { @MainActor in
                self?.dismissIfUnpinned()
            }
        }

        activationObserver = NSWorkspace.shared.notificationCenter.addObserver(
            forName: NSWorkspace.didActivateApplicationNotification,
            object: nil,
            queue: .main
        ) { [weak self] _ in
            Task { @MainActor in
                self?.dismissIfUnpinned()
            }
        }
    }

    private func dismissIfUnpinned() {
        guard expanded, !pinned else { return }
        dismiss()
    }

    private func handleHover(_ hovering: Bool) {
        hovered = hovering

        if hovering {
            closeWork?.cancel()
            closeWork = nil
            guard !expanded, !pinned, !holdOpen else { return }

            intentWork?.cancel()
            let work = DispatchWorkItem { [weak self] in
                guard let self, self.hovered, !self.expanded else { return }
                self.present()
            }
            intentWork = work
            // Small intent delay so passing over the notch does not open it.
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.3, execute: work)
        } else {
            intentWork?.cancel()
            intentWork = nil
            guard expanded, !pinned, !holdOpen else { return }
            scheduleDismiss(after: 0.22)
        }
    }

    private func scheduleDismiss(after delay: TimeInterval) {
        closeWork?.cancel()
        let work = DispatchWorkItem { [weak self] in
            guard let self,
                  self.expanded,
                  !self.hovered,
                  !self.pinned,
                  !self.holdOpen
            else { return }
            self.dismiss()
        }
        closeWork = work
        if delay > 0 {
            DispatchQueue.main.asyncAfter(deadline: .now() + delay, execute: work)
        } else {
            work.perform()
        }
    }

    private func present() {
        guard let panel, !expanded else { return }
        intentWork?.cancel()
        intentWork = nil
        closeWork?.cancel()
        closeWork = nil
        expanded = true
        collapseToken += 1

        // Grow the window before the SwiftUI frame animates. The extra area is
        // transparent and the content is still notch-sized, so this step is
        // invisible.
        panel.ignoresMouseEvents = false
        panel.setFrame(panelFrame(size: expandedSize), display: false)
        panel.orderFrontRegardless()
        model.expanded = true
    }

    private func dismiss() {
        guard let panel, expanded else { return }
        expanded = false
        collapseToken += 1
        let token = collapseToken
        model.highlightID = nil
        model.expanded = false

        // Stop accepting clicks immediately while the panel folds away, then
        // shrink the window back to the notch-sized hover target. Leaving a
        // large transparent window on screen would swallow clicks below it.
        panel.ignoresMouseEvents = true
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.32) { [weak self] in
            guard let self, self.collapseToken == token, !self.expanded else { return }
            let hasNotch = self.model.notchWidth > 0
            self.panel?.setFrame(self.panelFrame(size: self.collapsedSize), display: false)
            if hasNotch {
                self.panel?.ignoresMouseEvents = false
            } else {
                self.panel?.orderOut(nil)
            }
        }
    }

    private func panelFrame(size: NSSize) -> NSRect {
        guard let screen = targetScreen else {
            return NSRect(origin: .zero, size: size)
        }
        // Top edge of the screen on notched displays so the strip wraps the
        // camera cutout; just below the menu bar on non-notched displays.
        let topInset: CGFloat = model.notchWidth > 0 ? 0 : model.topStripHeight
        return NotchPlacement.frame(
            screenFrame: screen.frame,
            topInset: topInset,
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
        if let clickMonitor {
            NSEvent.removeMonitor(clickMonitor)
        }
        if let activationObserver {
            NSWorkspace.shared.notificationCenter.removeObserver(activationObserver)
        }
    }
}

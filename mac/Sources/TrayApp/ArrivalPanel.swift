import AppKit
import Foundation
import TrayCore

private final class ArrivalPanel: NSPanel {
    override var canBecomeKey: Bool { false }
    override var canBecomeMain: Bool { false }
}

@MainActor
final class ArrivalPanelController {
    private let size = NSSize(width: 250, height: 66)
    private var panel: ArrivalPanel?
    private var titleLabel: NSTextField?
    private var hideWork: DispatchWorkItem?

    func show(kind: ItemKind) {
        hideWork?.cancel()
        let panel = ensurePanel()
        titleLabel?.stringValue = kind == .image ? "Image from phone" : "Text from phone"
        position(panel)
        panel.orderFrontRegardless()
        let work = DispatchWorkItem { [weak panel] in
            panel?.orderOut(nil)
        }
        hideWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + 3, execute: work)
    }

    private func position(_ panel: NSPanel) {
        let mouse = NSEvent.mouseLocation
        let screen = NSScreen.screens.first { NSMouseInRect(mouse, $0.frame, false) }
            ?? NSScreen.main
            ?? NSScreen.screens.first
        guard let screen else { return }

        let topInset = screen.safeAreaInsets.top
        let leftArea = screen.auxiliaryTopLeftArea
        let rightArea = screen.auxiliaryTopRightArea
        let centerX: CGFloat
        if topInset > 0, let leftArea, let rightArea, rightArea.minX > leftArea.maxX {
            centerX = (leftArea.maxX + rightArea.minX) / 2
        } else {
            centerX = screen.frame.midX
        }
        let top = screen.frame.maxY
        let y = top - max(topInset, 24) - size.height - 6
        panel.setFrame(
            NSRect(
                x: centerX - size.width / 2,
                y: y,
                width: size.width,
                height: size.height
            ),
            display: true
        )
    }

    private func ensurePanel() -> ArrivalPanel {
        if let panel { return panel }

        let panel = ArrivalPanel(
            contentRect: NSRect(origin: .zero, size: size),
            styleMask: [.borderless, .nonactivatingPanel],
            backing: .buffered,
            defer: false
        )
        panel.level = .statusBar
        panel.isOpaque = false
        panel.backgroundColor = .clear
        panel.hasShadow = true
        panel.ignoresMouseEvents = true
        panel.hidesOnDeactivate = false
        panel.isReleasedWhenClosed = false
        panel.becomesKeyOnlyIfNeeded = true
        panel.animationBehavior = .utilityWindow
        panel.collectionBehavior = [
            .canJoinAllSpaces,
            .fullScreenAuxiliary,
            .stationary,
            .ignoresCycle,
        ]

        let effect = NSVisualEffectView()
        effect.material = .hudWindow
        effect.blendingMode = .behindWindow
        effect.state = .active
        effect.wantsLayer = true
        effect.layer?.cornerRadius = 14
        effect.layer?.masksToBounds = true
        panel.contentView = effect

        let icon = NSImageView()
        icon.image = NSImage(
            systemSymbolName: "doc.on.clipboard",
            accessibilityDescription: nil
        )
        icon.contentTintColor = .secondaryLabelColor
        icon.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            icon.widthAnchor.constraint(equalToConstant: 22),
            icon.heightAnchor.constraint(equalToConstant: 22),
        ])

        let title = NSTextField(labelWithString: "Text from phone")
        title.font = .systemFont(ofSize: 15, weight: .semibold)
        title.textColor = .labelColor
        let subtitle = NSTextField(labelWithString: "Copied · ⌘V")
        subtitle.font = .systemFont(ofSize: 12)
        subtitle.textColor = .secondaryLabelColor
        titleLabel = title

        let textStack = NSStackView(views: [title, subtitle])
        textStack.orientation = .vertical
        textStack.alignment = .leading
        textStack.spacing = 2
        textStack.setHuggingPriority(.defaultLow, for: .horizontal)

        let stack = NSStackView(views: [icon, textStack])
        stack.orientation = .horizontal
        stack.alignment = .centerY
        stack.spacing = 10
        stack.translatesAutoresizingMaskIntoConstraints = false
        effect.addSubview(stack)
        NSLayoutConstraint.activate([
            stack.leadingAnchor.constraint(equalTo: effect.leadingAnchor, constant: 14),
            stack.trailingAnchor.constraint(
                lessThanOrEqualTo: effect.trailingAnchor,
                constant: -14
            ),
            stack.centerYAnchor.constraint(equalTo: effect.centerYAnchor),
        ])

        panel.alphaValue = 1
        self.panel = panel
        return panel
    }
}

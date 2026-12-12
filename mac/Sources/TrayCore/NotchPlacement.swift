import Foundation

/// Places the notch extension just below the menu bar, centered horizontally.
public enum NotchPlacement {
    public static func frame(
        screenFrame: NSRect,
        topInset: CGFloat,
        size: NSSize
    ) -> NSRect {
        let inset = max(0, topInset)
        let idealX = screenFrame.midX - size.width / 2
        let minX = screenFrame.minX + 6
        let maxX = max(minX, screenFrame.maxX - size.width - 6)
        let x = min(max(idealX, minX), maxX)
        let y = screenFrame.maxY - inset - size.height
        return NSRect(x: x, y: y, width: size.width, height: size.height)
    }
}

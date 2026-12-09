import Foundation

public enum ArrivalPlacement {
    /// Places the arrival panel in the notch when the screen exposes auxiliary
    /// top areas, otherwise at top-centre. The result is always inside the
    /// screen's frame.
    public static func frame(
        screenFrame: NSRect,
        safeTop: CGFloat,
        leftArea: NSRect?,
        rightArea: NSRect?,
        size: NSSize
    ) -> NSRect {
        let centerX: CGFloat
        if safeTop > 0,
           let leftArea,
           let rightArea,
           rightArea.minX > leftArea.maxX
        {
            centerX = (leftArea.maxX + rightArea.minX) / 2
        } else {
            centerX = screenFrame.midX
        }
        let inset = max(safeTop, 24)
        let y = screenFrame.maxY - inset - size.height - 6
        let minX = screenFrame.minX + 6
        let maxX = max(minX, screenFrame.maxX - size.width - 6)
        let x = min(max(centerX - size.width / 2, minX), maxX)
        return NSRect(
            x: x,
            y: y,
            width: size.width,
            height: size.height
        )
    }
}

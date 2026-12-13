import SwiftUI

/// Phone and Mac badges joined by a dotted path. A pulse travels from the
/// phone to the Mac, then a ring arrives around the Mac badge. Paused while
/// the notch panel is collapsed.
struct PhoneMacLinkView: View {
    var active: Bool = true

    var body: some View {
        TimelineView(.animation(minimumInterval: 1.0 / 30.0, paused: !active)) { context in
            let phase = CGFloat(
                context.date.timeIntervalSinceReferenceDate
                    .truncatingRemainder(dividingBy: 2.4) / 2.4
            )
            HStack(spacing: 0) {
                phoneBadge()
                ConnectionPath(phase: phase)
                    .frame(maxWidth: .infinity)
                macBadge(phase: phase)
            }
        }
        .accessibilityLabel("Scan with Tray on Android")
    }

    private func phoneBadge() -> some View {
        ZStack {
            Circle()
                .fill(Color.white)
                .frame(width: 24, height: 24)
            Image(systemName: "iphone")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(.black)
        }
        .frame(width: 32, height: 32)
    }

    private func macBadge(phase: CGFloat) -> some View {
        let arrive = max(0, min(1, (phase - 0.78) / 0.22))
        return ZStack {
            if arrive > 0 {
                Circle()
                    .stroke(
                        Color.white.opacity(Double(1 - arrive) * 0.25),
                        lineWidth: 1
                    )
                    .frame(width: 26 + arrive * 6, height: 26 + arrive * 6)
            }
            Circle()
                .fill(Color.white)
                .frame(width: 24, height: 24)
            Image(systemName: "desktopcomputer")
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(.black)
        }
        .frame(width: 32, height: 32)
    }
}

private struct ConnectionPath: View {
    let phase: CGFloat

    var body: some View {
        Canvas { context, size in
            let y = size.height / 2
            var x: CGFloat = 2
            while x < size.width - 2 {
                context.fill(
                    Path(
                        ellipseIn: CGRect(
                            x: x - 1,
                            y: y - 1,
                            width: 2,
                            height: 2
                        )
                    ),
                    with: .color(.white.opacity(0.22))
                )
                x += 8
            }

            let px = 2 + (size.width - 4) * phase
            var trail = Path()
            trail.move(to: CGPoint(x: max(2, px - 18), y: y))
            trail.addLine(to: CGPoint(x: px, y: y))
            context.stroke(
                trail,
                with: .color(.white.opacity(0.3)),
                lineWidth: 1.2
            )
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: px - 6,
                        y: y - 6,
                        width: 12,
                        height: 12
                    )
                ),
                with: .color(.white.opacity(0.12))
            )
            context.fill(
                Path(
                    ellipseIn: CGRect(
                        x: px - 2.5,
                        y: y - 2.5,
                        width: 5,
                        height: 5
                    )
                ),
                with: .color(.white)
            )
        }
    }
}

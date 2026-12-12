import AppKit
import SwiftUI

@MainActor
final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.accessory)
        // The menu-bar extra's content is lazy, so create the shared state here
        // to start advertising and show the notch extension at launch.
        _ = AppState.shared
    }
}

@main
struct TrayApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var state = AppState.shared

    var body: some Scene {
        MenuBarExtra("Tray", systemImage: "doc.on.clipboard") {
            MenuBarView(state: state)
        }
        .menuBarExtraStyle(.menu)

        Window("Pair phone", id: "pair") {
            PairingView(state: state)
        }
        .defaultSize(width: 360, height: 560)
        .windowResizability(.contentSize)
    }
}

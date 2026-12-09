import AppKit
import SwiftUI

final class AppDelegate: NSObject, NSApplicationDelegate {
    func applicationDidFinishLaunching(_ notification: Notification) {
        NSApp.setActivationPolicy(.accessory)
    }
}

@main
struct TrayApp: App {
    @NSApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    @StateObject private var state = AppState()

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

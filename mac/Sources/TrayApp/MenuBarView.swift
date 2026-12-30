import AppKit
import SwiftUI
import TrayCore

struct MenuBarView: View {
    @ObservedObject var state: AppState
    @Environment(\.openWindow) private var openWindow

    var body: some View {
        Text(state.paired ? "Paired with \(state.phoneLabel ?? "phone")" : "Not paired")
        Text(state.advertising ? "Advertising on the local network" : "Not advertising")
        if let message = state.statusMessage {
            Divider()
            Text(message)
        }
        Divider()
        Button("Show Clipboard Panel") {
            state.notch.toggle()
        }
        Button("Pair phone…") {
            state.beginPairing(pinNotch: false)
            openWindow(id: "pair")
            NSApp.activate(ignoringOtherApps: true)
        }
        Button("Unpair") {
            state.unpair()
        }
        .disabled(!state.paired)
        Divider()
        Button("Quit Tray") {
            NSApp.terminate(nil)
        }
    }
}

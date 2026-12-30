import Foundation
import Network

public final class TrayServer {
    private let queue = DispatchQueue(label: "dev.febry.tray.server")
    private let store: PairingStore
    private let offers: PairingOfferStore
    private let sink: ClipboardSink
    private let source: ClipboardSource?
    private let macId: Data

    private var listener: NWListener?
    private var discoveryResponder: LocalDiscoveryResponder?
    private var activeConnections = 0
    private var nextConnectionID = 0
    private var started = false

    public var statusChanged: ((Bool, String?) -> Void)?
    public var pairingChanged: (() -> Void)?
    public var onReady: ((UInt16) -> Void)?
    public private(set) var boundPort: UInt16?

    private let advertise: Bool

    public init(
        store: PairingStore,
        offers: PairingOfferStore,
        sink: ClipboardSink,
        source: ClipboardSource? = nil,
        macId: Data,
        advertise: Bool = true
    ) {
        self.advertise = advertise
        self.store = store
        self.offers = offers
        self.sink = sink
        self.source = source
        self.macId = macId
    }

    public func start() {
        queue.async { [weak self] in
            self?.startLocked()
        }
    }

    private func startLocked() {
        guard !started else { return }
        started = true
        do {
            let parameters = NWParameters.tcp
            parameters.includePeerToPeer = true
            let listener = try NWListener(using: parameters, on: .any)
            if advertise {
                let name = LocalDiscovery.serviceName(macId: macId)
                let txt = TXTRecord.encode([
                    ("v", "1"),
                    ("id", macId.base64URLString),
                ])
                listener.service = NWListener.Service(
                    name: name,
                    type: "_tray._tcp",
                    domain: nil,
                    txtRecord: txt
                )
            }
            listener.stateUpdateHandler = { [weak self] state in
                guard let self else { return }
                switch state {
                case .ready:
                    self.boundPort = listener.port?.rawValue
                    if let port = self.boundPort {
                        DispatchQueue.main.async { [weak self] in
                            self?.onReady?(port)
                        }
                    }
                    self.report(advertising: true, message: nil)
                case .failed:
                    self.report(
                        advertising: false,
                        message: "Local network access is unavailable. Allow Tray in System Settings › Privacy & Security › Local Network, then relaunch."
                    )
                case .cancelled:
                    self.report(advertising: false, message: nil)
                case .waiting:
                    self.report(advertising: false, message: "Waiting for the local network…")
                default:
                    break
                }
            }
            listener.newConnectionHandler = { [weak self] connection in
                self?.accept(connection)
            }
            self.listener = listener
            if advertise {
                let responder = LocalDiscoveryResponder(macId: macId) { [weak self] in
                    self?.boundPort
                }
                responder.start(queue: queue)
                self.discoveryResponder = responder
            }
            listener.start(queue: queue)
        } catch {
            report(
                advertising: false,
                message: "Tray could not start its local-network listener."
            )
        }
    }

    private func accept(_ connection: NWConnection) {
        guard activeConnections < Limits.maxConnections else {
            connection.cancel()
            return
        }
        activeConnections += 1
        nextConnectionID += 1
        let connectionQueue = DispatchQueue(
            label: "dev.febry.tray.connection.\(nextConnectionID)"
        )
        let channel = NWConnectionChannel(connection: connection)
        let handler = ConnectionHandler(
            store: store,
            offers: offers,
            sink: sink,
            source: source,
            log: { reason in
                NSLog("Tray connection %@", reason)
            },
            onPairingChanged: { [weak self] in
                self?.pairingChanged?()
            }
        )
        channel.start()
        connectionQueue.async { [weak self] in
            handler.handle(channel)
            self?.queue.async {
                self?.activeConnections -= 1
            }
        }
    }

    private func report(advertising: Bool, message: String?) {
        DispatchQueue.main.async { [weak self] in
            self?.statusChanged?(advertising, message)
        }
    }
}

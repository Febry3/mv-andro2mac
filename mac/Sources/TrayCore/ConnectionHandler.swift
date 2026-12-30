import Foundation

/// A blocking byte stream with exact reads. Implementations are responsible for
/// enforcing the idle and whole-connection timeouts; the protocol handler never
/// assumes packet boundaries.
public protocol ByteChannel: AnyObject {
    func readExactly(_ count: Int) throws -> Data
    func write(_ data: Data) throws
    func close()
}

public final class ConnectionHandler {
    private let store: PairingStore
    private let offers: PairingOfferStore
    private let sink: ClipboardSink
    private let source: ClipboardSource?
    private let now: () -> Date
    private let random: (Int) -> Data
    private let log: (String) -> Void
    private let onPairingChanged: () -> Void

    public init(
        store: PairingStore,
        offers: PairingOfferStore,
        sink: ClipboardSink,
        source: ClipboardSource? = nil,
        now: @escaping () -> Date = Date.init,
        random: @escaping (Int) -> Data = Bytes.random,
        log: @escaping (String) -> Void = { _ in },
        onPairingChanged: @escaping () -> Void = {}
    ) {
        self.store = store
        self.offers = offers
        self.sink = sink
        self.source = source
        self.now = now
        self.random = random
        self.log = log
        self.onPairingChanged = onPairingChanged
    }

    public func handle(_ channel: ByteChannel) {
        do {
            try run(channel)
        } catch let error as TrayWireError {
            log("closed:\(reason(error))")
        } catch let error as ClipboardError {
            log("closed:\(error.code)")
        } catch {
            log("closed:internal")
        }
        channel.close()
    }

    private func run(_ channel: ByteChannel) throws {
        let serverNonce = random(Limits.nonceBytes)
        guard serverNonce.count == Limits.nonceBytes else {
            throw TrayWireError.badGreeting
        }
        try channel.write(Greeting(serverNonce: serverNonce).encoded())

        let prefixData = try channel.readExactly(Limits.requestPrefixBytes)
        let prefix: RequestPrefix
        do {
            prefix = try RequestPrefix.parse(prefixData)
        } catch {
            throw error
        }

        let stored = store.load()
        var pairingKey: Data?
        var keyCameFromOffer = false
        if let stored, stored.pairingId == prefix.pairingId {
            pairingKey = stored.key
        } else if let offer = offers.lookup(pairingId: prefix.pairingId) {
            pairingKey = offer.key
            keyCameFromOffer = true
        }
        // Unknown pairing ID: close without a response, learn nothing.
        guard let pairingKey else { return }

        let ciphertext = try channel.readExactly(prefix.ciphertextLength)
        let c2sKey = TrayCrypto.clientToServerKey(
            pairingKey: pairingKey,
            serverNonce: serverNonce,
            clientNonce: prefix.clientNonce
        )
        let s2cKey = TrayCrypto.serverToClientKey(
            pairingKey: pairingKey,
            serverNonce: serverNonce,
            clientNonce: prefix.clientNonce
        )

        let opened: OpenedRequest
        do {
            opened = try RequestWire.open(
                prefixData: prefixData,
                ciphertextAndTag: ciphertext,
                serverNonce: serverNonce,
                key: c2sKey
            )
        } catch TrayWireError.unsupportedType {
            try respond(
                .error(ProtocolCode.unsupportedType),
                channel: channel,
                key: s2cKey,
                serverNonce: serverNonce,
                clientNonce: prefix.clientNonce
            )
            return
        } catch TrayWireError.malformedHeader {
            try respond(
                .error(ProtocolCode.invalidPayload),
                channel: channel,
                key: s2cKey,
                serverNonce: serverNonce,
                clientNonce: prefix.clientNonce
            )
            return
        } catch {
            // Authentication failure, replay, truncation: no response.
            return
        }

        if opened.header.kind == .pair {
            try handlePair(
                opened: opened,
                stored: stored,
                pairingKey: pairingKey,
                channel: channel,
                key: s2cKey,
                serverNonce: serverNonce,
                clientNonce: prefix.clientNonce
            )
            return
        }

        // An offer key authenticates pairing only. Anything else is unpaired.
        guard !keyCameFromOffer, let stored, stored.pairingId == prefix.pairingId else {
            return
        }

        if opened.header.kind == .pull {
            if let code = opened.header.validationCode(payloadCount: opened.payload.count) {
                try respondPull(
                    .error(code),
                    channel: channel,
                    key: s2cKey,
                    serverNonce: serverNonce,
                    clientNonce: prefix.clientNonce
                )
                return
            }
            try handlePull(
                channel: channel,
                key: s2cKey,
                serverNonce: serverNonce,
                clientNonce: prefix.clientNonce
            )
            return
        }

        guard let code = opened.header.validationCode(payloadCount: opened.payload.count) else {
            try deliver(
                opened: opened,
                channel: channel,
                key: s2cKey,
                serverNonce: serverNonce,
                clientNonce: prefix.clientNonce
            )
            return
        }
        try respond(
            .error(code),
            channel: channel,
            key: s2cKey,
            serverNonce: serverNonce,
            clientNonce: prefix.clientNonce
        )
    }

    private func deliver(
        opened: OpenedRequest,
        channel: ByteChannel,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws {
        switch opened.header.kind {
        case .text:
            guard let text = String(data: opened.payload, encoding: .utf8) else {
                try respond(
                    .error(ProtocolCode.invalidPayload),
                    channel: channel,
                    key: key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
                return
            }
            do {
                try sink.write(.text(text))
            } catch let error as ClipboardError {
                try respond(
                    .error(error.code),
                    channel: channel,
                    key: key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
                return
            } catch {
                try respond(
                    .error(ProtocolCode.clipboardFailed),
                    channel: channel,
                    key: key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
                return
            }
        case .image:
            do {
                try sink.write(.image(opened.payload, mime: opened.header.mime))
            } catch let error as ClipboardError {
                try respond(
                    .error(error.code),
                    channel: channel,
                    key: key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
                return
            } catch {
                try respond(
                    .error(ProtocolCode.clipboardFailed),
                    channel: channel,
                    key: key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
                return
            }
        case .pair, .pull:
            return
        }
        try respond(
            .ok,
            channel: channel,
            key: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
    }

    private func handlePair(
        opened: OpenedRequest,
        stored: StoredPairing?,
        pairingKey: Data,
        channel: ByteChannel,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws {
        let pairingId = opened.prefix.pairingId
        guard let offer = offers.lookup(pairingId: pairingId) else {
            if stored?.pairingId == pairingId {
                try respond(
                    .error(ProtocolCode.pairingReused),
                    channel: channel,
                    key: key,
                    serverNonce: serverNonce,
                    clientNonce: clientNonce
                )
            }
            return
        }
        if offer.used {
            try respond(
                .error(ProtocolCode.pairingReused),
                channel: channel,
                key: key,
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
            return
        }
        if now() >= offer.expiresAt {
            try respond(
                .error(ProtocolCode.pairingExpired),
                channel: channel,
                key: key,
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
            return
        }
        if let code = opened.header.validationCode(payloadCount: opened.payload.count) {
            try respond(
                .error(code),
                channel: channel,
                key: key,
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
            return
        }
        guard let label = String(data: opened.payload, encoding: .utf8) else {
            try respond(
                .error(ProtocolCode.invalidPayload),
                channel: channel,
                key: key,
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
            return
        }
        do {
            try store.save(
                StoredPairing(key: offer.key, pairingId: pairingId, phoneLabel: label)
            )
        } catch {
            // No success response if the key could not be stored.
            log("closed:pair_store_failed")
            return
        }
        offers.markUsed(pairingId: pairingId)
        onPairingChanged()
        try respond(
            .ok,
            channel: channel,
            key: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
    }

    private func handlePull(
        channel: ByteChannel,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws {
        guard let source else {
            try respondPull(
                .empty,
                channel: channel,
                key: key,
                serverNonce: serverNonce,
                clientNonce: clientNonce
            )
            return
        }
        let response: PullResponse
        do {
            if let item = try source.readLatest() {
                switch item {
                case .text(let text):
                    if text.utf8.count <= Limits.maxTextBytes {
                        response = .text(text)
                    } else {
                        response = .error(ProtocolCode.invalidPayload)
                    }
                case .image(let data, let mime):
                    if ItemHeader.imageMIMETypes.contains(mime),
                       data.count <= Limits.maxImageBytes {
                        response = .image(data, mime: mime)
                    } else {
                        response = .error(ProtocolCode.invalidPayload)
                    }
                }
            } else {
                response = .empty
            }
        } catch let error as ClipboardError {
            response = .error(error.code)
        } catch {
            response = .error(ProtocolCode.clipboardFailed)
        }
        try respondPull(
            response,
            channel: channel,
            key: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
    }

    private func respond(
        _ response: ServerResponse,
        channel: ByteChannel,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws {
        let iv = random(Limits.ivBytes)
        guard iv.count == Limits.ivBytes else { throw TrayWireError.badResponse }
        let frame = try ResponseWire.seal(
            response,
            key: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce,
            iv: iv
        )
        try channel.write(frame)
    }

    private func respondPull(
        _ response: PullResponse,
        channel: ByteChannel,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws {
        let iv = random(Limits.ivBytes)
        guard iv.count == Limits.ivBytes else { throw TrayWireError.badResponse }
        let frame = try PullResponseWire.seal(
            response,
            key: key,
            serverNonce: serverNonce,
            clientNonce: clientNonce,
            iv: iv
        )
        try channel.write(frame)
    }

    private func reason(_ error: TrayWireError) -> String {
        switch error {
        case .truncated: return "truncated"
        case .badGreeting: return "bad_greeting"
        case .badPrefix: return "bad_prefix"
        case .oversizedCiphertext: return "oversized_ctlen"
        case .authenticationFailed: return "auth_failed"
        case .malformedHeader: return "malformed_header"
        case .unsupportedType: return "unsupported_type"
        case .invalidPayload: return "invalid_payload"
        case .badResponse: return "bad_response"
        case .timedOut: return "timeout"
        case .connectionLimit: return "connection_limit"
        }
    }
}

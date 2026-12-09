import Foundation

public struct StoredPairing: Equatable {
    public var key: Data
    public var pairingId: Data
    public var phoneLabel: String?

    public init(key: Data, pairingId: Data, phoneLabel: String? = nil) {
        self.key = key
        self.pairingId = pairingId
        self.phoneLabel = phoneLabel
    }
}

public protocol PairingStore: AnyObject {
    func load() -> StoredPairing?
    func save(_ pairing: StoredPairing) throws
    func delete() throws
}

public final class InMemoryPairingStore: PairingStore {
    private let lock = NSLock()
    private var pairing: StoredPairing?

    public init(pairing: StoredPairing? = nil) {
        self.pairing = pairing
    }

    public func load() -> StoredPairing? {
        lock.lock()
        defer { lock.unlock() }
        return pairing
    }

    public func save(_ pairing: StoredPairing) throws {
        lock.lock()
        defer { lock.unlock() }
        self.pairing = pairing
    }

    public func delete() throws {
        lock.lock()
        defer { lock.unlock() }
        pairing = nil
    }
}

public struct PairingOffer: Equatable {
    public let key: Data
    public let pairingId: Data
    public let createdAt: Date
    public let expiresAt: Date
    public var used: Bool
}

public final class PairingOfferStore {
    private let lock = NSLock()
    private var offer: PairingOffer?

    public init() {}

    public func create(now: Date = Date()) -> PairingOffer {
        let created = PairingOffer(
            key: Bytes.random(Limits.keyBytes),
            pairingId: Bytes.random(Limits.pairingIdBytes),
            createdAt: now,
            expiresAt: now.addingTimeInterval(Limits.pairingOfferLifetime),
            used: false
        )
        lock.lock()
        offer = created
        lock.unlock()
        return created
    }

    public func current() -> PairingOffer? {
        lock.lock()
        defer { lock.unlock() }
        return offer
    }

    public func lookup(pairingId: Data) -> PairingOffer? {
        lock.lock()
        defer { lock.unlock() }
        guard let offer, offer.pairingId == pairingId else { return nil }
        return offer
    }

    public func markUsed(pairingId: Data) {
        lock.lock()
        defer { lock.unlock() }
        guard var offer, offer.pairingId == pairingId else { return }
        offer.used = true
        self.offer = offer
    }

    public func discard() {
        lock.lock()
        defer { lock.unlock() }
        offer = nil
    }
}

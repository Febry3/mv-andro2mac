import Foundation

public struct Greeting {
    public let serverNonce: Data

    public init(serverNonce: Data) {
        self.serverNonce = serverNonce
    }

    public func encoded() -> Data {
        Limits.magic + serverNonce
    }

    public static func parse(_ data: Data) throws -> Greeting {
        guard data.count == Limits.greetingBytes,
              data.slice(0, 4) == Limits.magic
        else {
            throw TrayWireError.badGreeting
        }
        return Greeting(serverNonce: data.slice(4, Limits.greetingBytes))
    }
}

public struct RequestPrefix: Equatable {
    public let pairingId: Data
    public let clientNonce: Data
    public let iv: Data
    public let ciphertextLength: Int

    public init(pairingId: Data, clientNonce: Data, iv: Data, ciphertextLength: Int) {
        self.pairingId = pairingId
        self.clientNonce = clientNonce
        self.iv = iv
        self.ciphertextLength = ciphertextLength
    }

    public func encoded() -> Data {
        Limits.magic
            + pairingId
            + clientNonce
            + iv
            + Bytes.be32(ciphertextLength)
    }

    public static func parse(_ data: Data) throws -> RequestPrefix {
        guard data.count == Limits.requestPrefixBytes,
              data.slice(0, 4) == Limits.magic
        else {
            throw TrayWireError.badPrefix
        }
        guard let length = Bytes.readBE32(data, at: 64),
              length >= 4 + 2 + Limits.tagBytes,
              length <= Limits.maxRequestCiphertext
        else {
            throw TrayWireError.oversizedCiphertext
        }
        return RequestPrefix(
            pairingId: data.slice(4, 20),
            clientNonce: data.slice(20, 52),
            iv: data.slice(52, 64),
            ciphertextLength: length
        )
    }
}

public struct SealedRequest {
    public let pairingId: Data
    public let clientNonce: Data
    public let iv: Data
    public let header: ItemHeader
    public let payload: Data
    public let prefix: Data
    public let ciphertextAndTag: Data

    public var encoded: Data { prefix + ciphertextAndTag }
}

public struct OpenedRequest {
    public let prefix: RequestPrefix
    public let header: ItemHeader
    public let payload: Data
}

public enum RequestWire {
    public static func seal(
        header: ItemHeader,
        payload: Data,
        pairingId: Data,
        clientNonce: Data,
        iv: Data,
        serverNonce: Data,
        key: Data
    ) throws -> SealedRequest {
        guard pairingId.count == Limits.pairingIdBytes,
              clientNonce.count == Limits.nonceBytes,
              iv.count == Limits.ivBytes
        else {
            throw TrayWireError.badPrefix
        }
        let headerData = header.encoded()
        guard headerData.count <= Limits.maxHeaderBytes else {
            throw TrayWireError.malformedHeader
        }
        let plaintext = Bytes.be32(headerData.count) + headerData + payload
        let ciphertextLength = plaintext.count + Limits.tagBytes
        guard ciphertextLength <= Limits.maxRequestCiphertext else {
            throw TrayWireError.oversizedCiphertext
        }
        let draft = RequestPrefix(
            pairingId: pairingId,
            clientNonce: clientNonce,
            iv: iv,
            ciphertextLength: ciphertextLength
        )
        let prefix = draft.encoded()
        let aad = serverNonce + prefix
        let sealed = try TrayCrypto.seal(plaintext, key: key, iv: iv, aad: aad)
        return SealedRequest(
            pairingId: pairingId,
            clientNonce: clientNonce,
            iv: iv,
            header: header,
            payload: payload,
            prefix: prefix,
            ciphertextAndTag: sealed
        )
    }

    public static func open(
        prefixData: Data,
        ciphertextAndTag: Data,
        serverNonce: Data,
        key: Data
    ) throws -> OpenedRequest {
        let prefix = try RequestPrefix.parse(prefixData)
        guard ciphertextAndTag.count == prefix.ciphertextLength else {
            throw TrayWireError.truncated
        }
        let aad = serverNonce + prefixData
        let plaintext = try TrayCrypto.open(
            ciphertextAndTag: ciphertextAndTag,
            key: key,
            iv: prefix.iv,
            aad: aad
        )
        guard plaintext.count >= 4,
              let headerLength = Bytes.readBE32(plaintext, at: 0),
              headerLength >= 2,
              headerLength <= Limits.maxHeaderBytes,
              plaintext.count >= 4 + headerLength
        else {
            throw TrayWireError.malformedHeader
        }
        let headerData = plaintext.slice(4, 4 + headerLength)
        let payload = plaintext.slice(4 + headerLength, plaintext.count)
        let header = try ItemHeader.parse(headerData)
        return OpenedRequest(prefix: prefix, header: header, payload: payload)
    }
}

public enum ResponseWire {
    public static func seal(
        _ response: ServerResponse,
        key: Data,
        serverNonce: Data,
        clientNonce: Data,
        iv: Data
    ) throws -> Data {
        guard iv.count == Limits.ivBytes else { throw TrayWireError.badResponse }
        let aad = serverNonce + clientNonce
        let ciphertext = try TrayCrypto.seal(response.encoded, key: key, iv: iv, aad: aad)
        guard ciphertext.count <= Limits.maxResponseCiphertext else {
            throw TrayWireError.badResponse
        }
        return Bytes.be32(ciphertext.count) + iv + ciphertext
    }

    public static func open(
        _ frame: Data,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws -> ServerResponse {
        guard frame.count >= Limits.responsePrefixBytes,
              let length = Bytes.readBE32(frame, at: 0),
              length >= Limits.tagBytes,
              length <= Limits.maxResponseCiphertext,
              frame.count == Limits.responsePrefixBytes + length
        else {
            throw TrayWireError.badResponse
        }
        let iv = frame.slice(4, 16)
        let ciphertext = frame.slice(16, 16 + length)
        let aad = serverNonce + clientNonce
        let plaintext = try TrayCrypto.open(
            ciphertextAndTag: ciphertext,
            key: key,
            iv: iv,
            aad: aad
        )
        return try ServerResponse.parse(plaintext)
    }
}

public enum PullResponseWire {
    public static func seal(
        _ response: PullResponse,
        key: Data,
        serverNonce: Data,
        clientNonce: Data,
        iv: Data
    ) throws -> Data {
        guard iv.count == Limits.ivBytes else { throw TrayWireError.badResponse }
        let plaintext = response.encodedPlaintext
        let ctLen = plaintext.count + Limits.tagBytes
        guard ctLen <= Limits.maxPullResponseCiphertext else {
            throw TrayWireError.badResponse
        }
        let aad = serverNonce + clientNonce
        let ciphertext = try TrayCrypto.seal(plaintext, key: key, iv: iv, aad: aad)
        return Bytes.be32(ciphertext.count) + iv + ciphertext
    }

    public static func open(
        _ frame: Data,
        key: Data,
        serverNonce: Data,
        clientNonce: Data
    ) throws -> PullResponse {
        guard frame.count >= Limits.responsePrefixBytes,
              let length = Bytes.readBE32(frame, at: 0),
              length >= 4 + 2 + Limits.tagBytes,
              length <= Limits.maxPullResponseCiphertext,
              frame.count == Limits.responsePrefixBytes + length
        else {
            throw TrayWireError.badResponse
        }
        let iv = frame.slice(4, 16)
        let ciphertext = frame.slice(16, 16 + length)
        let aad = serverNonce + clientNonce
        let plaintext = try TrayCrypto.open(
            ciphertextAndTag: ciphertext,
            key: key,
            iv: iv,
            aad: aad
        )
        return try PullResponse.parsePlaintext(plaintext)
    }
}

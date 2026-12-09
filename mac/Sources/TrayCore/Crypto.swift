import CryptoKit
import Foundation

public enum TrayCrypto {
    public static let clientToServerLabel = "tray/v1/c2s"
    public static let serverToClientLabel = "tray/v1/s2c"

    public static func deriveKey(
        masterKey: Data,
        label: String,
        serverNonce: Data,
        clientNonce: Data
    ) -> Data {
        let key = SymmetricKey(data: masterKey)
        let message = Data(label.utf8) + serverNonce + clientNonce
        let code = HMAC<SHA256>.authenticationCode(for: message, using: key)
        return Data(code)
    }

    public static func clientToServerKey(
        pairingKey: Data,
        serverNonce: Data,
        clientNonce: Data
    ) -> Data {
        deriveKey(
            masterKey: pairingKey,
            label: clientToServerLabel,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
    }

    public static func serverToClientKey(
        pairingKey: Data,
        serverNonce: Data,
        clientNonce: Data
    ) -> Data {
        deriveKey(
            masterKey: pairingKey,
            label: serverToClientLabel,
            serverNonce: serverNonce,
            clientNonce: clientNonce
        )
    }

    public static func seal(
        _ plaintext: Data,
        key: Data,
        iv: Data,
        aad: Data
    ) throws -> Data {
        guard key.count == Limits.keyBytes, iv.count == Limits.ivBytes else {
            throw TrayWireError.authenticationFailed
        }
        let box = try AES.GCM.seal(
            plaintext,
            using: SymmetricKey(data: key),
            nonce: AES.GCM.Nonce(data: iv),
            authenticating: aad
        )
        return Data(box.ciphertext + box.tag)
    }

    public static func open(
        ciphertextAndTag: Data,
        key: Data,
        iv: Data,
        aad: Data
    ) throws -> Data {
        guard key.count == Limits.keyBytes,
              iv.count == Limits.ivBytes,
              ciphertextAndTag.count >= Limits.tagBytes
        else {
            throw TrayWireError.authenticationFailed
        }
        let ciphertext = ciphertextAndTag.slice(0, ciphertextAndTag.count - Limits.tagBytes)
        let tag = ciphertextAndTag.slice(ciphertextAndTag.count - Limits.tagBytes, ciphertextAndTag.count)
        do {
            let box = try AES.GCM.SealedBox(
                nonce: AES.GCM.Nonce(data: iv),
                ciphertext: ciphertext,
                tag: tag
            )
            return try AES.GCM.open(box, using: SymmetricKey(data: key), authenticating: aad)
        } catch {
            throw TrayWireError.authenticationFailed
        }
    }
}

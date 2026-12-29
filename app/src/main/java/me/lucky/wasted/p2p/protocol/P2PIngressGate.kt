package me.lucky.wasted.p2p.protocol

/**
 * Pure ingress gate for P2P messages.
 *
 * The gate covers both layers of the existing P2P trust boundary:
 * 1. Transport authentication in [me.lucky.wasted.p2p.network.MessageServer]: a client
 *    certificate must be present, the handshake must name the certificate holder and match the
 *    presented leaf-certificate hash, paired peers must still present their pinned certificate,
 *    and each message must be addressed from the TLS peer to this device.
 * 2. Controller admission in [me.lucky.wasted.p2p.P2PController]: revoked peers are dropped and
 *    RESET_COMMAND requires a paired peer (`pairedAt > 0`).
 *
 * Keeping this logic Android-free lets JVM tests exercise the complete gate, including
 * revoked/unpaired/unauthenticated-transport cases, without sockets, binder, or a device.
 */
object P2PIngressGate {

    sealed class HandshakeResult {
        data class Accepted(
            val peerId: String,
            val peerName: String,
            val certificateHash: String,
        ) : HandshakeResult()

        data class Rejected(val reason: Reason) : HandshakeResult()
    }

    enum class Reason {
        NO_CERTIFICATE,
        TIMEOUT,
        INVALID_FORMAT,
        CERTIFICATE_MISMATCH,
        INVALID_IDENTITY,
    }

    fun verifyHandshakeLine(
        handshakeData: String?,
        actualCertificateHash: String?,
    ): HandshakeResult {
        if (actualCertificateHash.isNullOrBlank()) {
            return HandshakeResult.Rejected(Reason.NO_CERTIFICATE)
        }
        if (handshakeData == null) {
            return HandshakeResult.Rejected(Reason.TIMEOUT)
        }
        val parts = handshakeData.split("|")
        if (parts.size != 3) {
            return HandshakeResult.Rejected(Reason.INVALID_FORMAT)
        }
        val remotePeerId = parts[0]
        val remotePeerName = parts[1]
        val claimedCertHash = parts[2]
        if (!claimedCertHash.equals(actualCertificateHash, ignoreCase = true)) {
            return HandshakeResult.Rejected(Reason.CERTIFICATE_MISMATCH)
        }
        if (remotePeerId.isBlank() || remotePeerName.length !in 1..80) {
            return HandshakeResult.Rejected(Reason.INVALID_IDENTITY)
        }
        return HandshakeResult.Accepted(
            peerId = remotePeerId,
            peerName = remotePeerName,
            certificateHash = actualCertificateHash,
        )
    }

    /** A paired peer must still present the certificate pinned at pairing time. */
    fun matchesPairedCertificatePin(
        peerPaired: Boolean,
        pinnedCertificateHash: String?,
        actualCertificateHash: String?,
    ): Boolean {
        if (!peerPaired) return true
        if (actualCertificateHash.isNullOrBlank()) return false
        return pinnedCertificateHash?.equals(actualCertificateHash, ignoreCase = true) == true
    }

    /** Reject messages not bound to the TLS-authenticated peer and addressed to this device. */
    fun isMessageIdentityValid(
        messageFromDeviceId: String?,
        messageToDeviceId: String?,
        authenticatedPeerId: String?,
        localDeviceId: String?,
    ): Boolean =
        authenticatedPeerId != null &&
            localDeviceId != null &&
            messageFromDeviceId == authenticatedPeerId &&
            messageToDeviceId == localDeviceId

    fun isRevokedSender(fromDeviceId: String?, revokedPeerIds: Set<String>): Boolean =
        fromDeviceId != null && revokedPeerIds.contains(fromDeviceId)

    /**
     * Controller-level gate for reset commands: only a non-revoked, paired peer is admitted.
     * Missing peer rows and `pairedAt <= 0` are unpaired and rejected.
     */
    fun admitPairedCommandMessage(
        fromDeviceId: String?,
        revokedPeerIds: Set<String>,
        peerPairedAt: Long?,
    ): Boolean =
        !fromDeviceId.isNullOrBlank() &&
            !revokedPeerIds.contains(fromDeviceId) &&
            P2PResetCommandHandler.isPairedPeer(peerPairedAt)
}

package me.lucky.wasted.p2p.protocol

import java.io.File

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class P2PIngressGateTest {

    private val actualHash = "aa".repeat(32)
    private val otherHash = "bb".repeat(32)

    private fun acceptedPeer(): P2PIngressGate.HandshakeResult.Accepted {
        val result = P2PIngressGate.verifyHandshakeLine(
            handshakeData = "peer-1|Phone B|$actualHash",
            actualCertificateHash = actualHash,
        )
        assertTrue(result is P2PIngressGate.HandshakeResult.Accepted)
        return result as P2PIngressGate.HandshakeResult.Accepted
    }

    private fun rejectionReason(result: P2PIngressGate.HandshakeResult): P2PIngressGate.Reason {
        assertTrue(result is P2PIngressGate.HandshakeResult.Rejected)
        return (result as P2PIngressGate.HandshakeResult.Rejected).reason
    }

    @Test
    fun `valid handshake with matching certificate and identity is accepted`() {
        val handshake = acceptedPeer()

        assertEquals("peer-1", handshake.peerId)
        assertEquals("Phone B", handshake.peerName)
        assertEquals(actualHash, handshake.certificateHash)
    }

    @Test
    fun `unauthenticated transport without client certificate is rejected`() {
        val result = P2PIngressGate.verifyHandshakeLine(
            handshakeData = "peer-1|Phone B|$actualHash",
            actualCertificateHash = null,
        )

        assertEquals(P2PIngressGate.Reason.NO_CERTIFICATE, rejectionReason(result))
        assertFalse(
            P2PIngressGate.isMessageIdentityValid(
                "peer-1",
                "local-device",
                authenticatedPeerId = null,
                localDeviceId = "local-device",
            ),
        )
    }

    @Test
    fun `unauthenticated handshake timeout malformed line and certificate mismatch are rejected`() {
        assertEquals(
            P2PIngressGate.Reason.TIMEOUT,
            rejectionReason(P2PIngressGate.verifyHandshakeLine(null, actualHash)),
        )
        assertEquals(
            P2PIngressGate.Reason.INVALID_FORMAT,
            rejectionReason(P2PIngressGate.verifyHandshakeLine("peer-1|Phone B", actualHash)),
        )
        assertEquals(
            P2PIngressGate.Reason.INVALID_FORMAT,
            rejectionReason(
                P2PIngressGate.verifyHandshakeLine("peer-1|Phone B|$actualHash|extra", actualHash),
            ),
        )
        assertEquals(
            P2PIngressGate.Reason.CERTIFICATE_MISMATCH,
            rejectionReason(
                P2PIngressGate.verifyHandshakeLine("peer-1|Phone B|$otherHash", actualHash),
            ),
        )
    }

    @Test
    fun `invalid peer identity is rejected`() {
        assertEquals(
            P2PIngressGate.Reason.INVALID_IDENTITY,
            rejectionReason(
                P2PIngressGate.verifyHandshakeLine(" |Phone B|$actualHash", actualHash),
            ),
        )
        assertEquals(
            P2PIngressGate.Reason.INVALID_IDENTITY,
            rejectionReason(
                P2PIngressGate.verifyHandshakeLine("peer-1||$actualHash", actualHash),
            ),
        )
        assertEquals(
            P2PIngressGate.Reason.INVALID_IDENTITY,
            rejectionReason(
                P2PIngressGate.verifyHandshakeLine(
                    "peer-1|${"x".repeat(81)}|$actualHash",
                    actualHash,
                ),
            ),
        )
    }

    @Test
    fun `paired peer presenting a changed certificate is rejected`() {
        assertTrue(
            P2PIngressGate.matchesPairedCertificatePin(
                peerPaired = true,
                pinnedCertificateHash = actualHash,
                actualCertificateHash = actualHash,
            ),
        )
        assertTrue(
            P2PIngressGate.matchesPairedCertificatePin(
                peerPaired = true,
                pinnedCertificateHash = actualHash.uppercase(),
                actualCertificateHash = actualHash,
            ),
        )
        assertFalse(
            P2PIngressGate.matchesPairedCertificatePin(
                peerPaired = true,
                pinnedCertificateHash = actualHash,
                actualCertificateHash = otherHash,
            ),
        )
        assertFalse(
            P2PIngressGate.matchesPairedCertificatePin(
                peerPaired = true,
                pinnedCertificateHash = null,
                actualCertificateHash = actualHash,
            ),
        )
        assertTrue(
            P2PIngressGate.matchesPairedCertificatePin(
                peerPaired = false,
                pinnedCertificateHash = null,
                actualCertificateHash = actualHash,
            ),
        )
    }

    @Test
    fun `messages not bound to the authenticated TLS peer or local device are rejected`() {
        val handshake = acceptedPeer()

        assertTrue(
            P2PIngressGate.isMessageIdentityValid(
                messageFromDeviceId = handshake.peerId,
                messageToDeviceId = "local-device",
                authenticatedPeerId = handshake.peerId,
                localDeviceId = "local-device",
            ),
        )
        assertFalse(
            P2PIngressGate.isMessageIdentityValid(
                messageFromDeviceId = "other-peer",
                messageToDeviceId = "local-device",
                authenticatedPeerId = handshake.peerId,
                localDeviceId = "local-device",
            ),
        )
        assertFalse(
            P2PIngressGate.isMessageIdentityValid(
                messageFromDeviceId = handshake.peerId,
                messageToDeviceId = "other-device",
                authenticatedPeerId = handshake.peerId,
                localDeviceId = "local-device",
            ),
        )
        assertFalse(
            P2PIngressGate.isMessageIdentityValid(
                messageFromDeviceId = handshake.peerId,
                messageToDeviceId = "local-device",
                authenticatedPeerId = null,
                localDeviceId = "local-device",
            ),
        )
        assertFalse(
            P2PIngressGate.isMessageIdentityValid(
                messageFromDeviceId = handshake.peerId,
                messageToDeviceId = "local-device",
                authenticatedPeerId = handshake.peerId,
                localDeviceId = null,
            ),
        )
    }

    @Test
    fun `revoked paired peer is rejected by controller gate`() {
        val revoked = setOf("peer-1")

        assertTrue(P2PIngressGate.isRevokedSender("peer-1", revoked))
        assertFalse(
            P2PIngressGate.admitPairedCommandMessage(
                fromDeviceId = "peer-1",
                revokedPeerIds = revoked,
                peerPairedAt = 1_000L,
            ),
        )
    }

    @Test
    fun `unpaired missing negative or blank peers are rejected by controller gate`() {
        val revoked = emptySet<String>()

        assertFalse(P2PIngressGate.admitPairedCommandMessage("peer-1", revoked, peerPairedAt = null))
        assertFalse(P2PIngressGate.admitPairedCommandMessage("peer-1", revoked, peerPairedAt = 0L))
        assertFalse(P2PIngressGate.admitPairedCommandMessage("peer-1", revoked, peerPairedAt = -1L))
        assertFalse(P2PIngressGate.admitPairedCommandMessage(null, revoked, peerPairedAt = 1_000L))
        assertFalse(P2PIngressGate.admitPairedCommandMessage("", revoked, peerPairedAt = 1_000L))
    }

    @Test
    fun `paired non revoked peer is admitted after full transport gate`() {
        val handshake = acceptedPeer()
        val revoked = emptySet<String>()
        val pairedAt = 1_000L

        val authenticated =
            P2PIngressGate.verifyHandshakeLine("peer-1|Phone B|$actualHash", actualHash)
        assertTrue(authenticated is P2PIngressGate.HandshakeResult.Accepted)
        val accepted = authenticated as P2PIngressGate.HandshakeResult.Accepted
        assertTrue(
            P2PIngressGate.matchesPairedCertificatePin(
                peerPaired = true,
                pinnedCertificateHash = actualHash,
                actualCertificateHash = accepted.certificateHash,
            ),
        )
        assertTrue(
            P2PIngressGate.isMessageIdentityValid(
                messageFromDeviceId = handshake.peerId,
                messageToDeviceId = "local-device",
                authenticatedPeerId = accepted.peerId,
                localDeviceId = "local-device",
            ),
        )
        assertTrue(
            P2PIngressGate.admitPairedCommandMessage(
                fromDeviceId = accepted.peerId,
                revokedPeerIds = revoked,
                peerPairedAt = pairedAt,
            ),
        )
    }

    @Test
    fun `production transport and controller paths use the shared ingress gate`() {
        val repoRoot = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "app/src/main/java/me/lucky/wasted").isDirectory }
            ?: error("Could not locate repository root from ${File("").absolutePath}")
        val sourceRoot = File(repoRoot, "app/src/main/java/me/lucky/wasted")

        val controller = File(sourceRoot, "p2p/P2PController.kt").readText()
        assertTrue(controller.contains("P2PIngressGate.isRevokedSender"))
        assertTrue(controller.contains("P2PIngressGate.admitPairedCommandMessage"))
        assertTrue(controller.contains("remoteControlManager.handleResetCommandMessage(message)"))

        val server = File(sourceRoot, "p2p/network/MessageServer.kt").readText()
        assertTrue(server.contains("P2PIngressGate.verifyHandshakeLine"))
        assertTrue(server.contains("P2PIngressGate.matchesPairedCertificatePin"))
        assertTrue(server.contains("P2PIngressGate.isMessageIdentityValid"))
        assertFalse(
            "MessageServer must not bypass the shared transport gate",
            server.contains("message.fromDeviceId != remotePeerId"),
        )
    }
}

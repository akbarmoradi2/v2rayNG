package com.v2ray.ang.ui.hardvpn

import com.v2ray.ang.ui.hardvpn.data.WireGuardConfigSupport
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Structural pre-import checks for WireGuard/AmneziaWG configurations.
 * (Authoritative validation is the genuine AmneziaWG Config.parse at runtime;
 * these tests cover the pure summary layer only. Keys below are dummy values.)
 */
class WireGuardConfigSupportTest {

    private val plainWireGuard = """
        [Interface]
        PrivateKey = AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKK0=
        Address = 10.0.0.2/32
        DNS = 1.1.1.1

        [Peer]
        PublicKey = ZZZZYYYYXXXXWWWWVVVVUUUUTTTTSSSSRRRRQQQQPP0=
        Endpoint = vpn.example.com:51820
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()

    private val amnezia = """
        [Interface]
        PrivateKey = AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKK0=
        Address = 10.0.0.2/32
        Jc = 4
        Jmin = 40
        Jmax = 70
        S1 = 15
        S2 = 15
        H1 = 123456789
        H2 = 234567890
        H3 = 345678901
        H4 = 456789012

        [Peer]
        PublicKey = ZZZZYYYYXXXXWWWWVVVVUUUUTTTTSSSSRRRRQQQQPP0=
        Endpoint = vpn.example.com:51820
        AllowedIPs = 0.0.0.0/0

        [Peer]
        PublicKey = MMMMNNNNOOOOPPPPQQQQRRRRSSSSTTTTUUUUVVVVWW0=
        Endpoint = backup.example.com:51820
        AllowedIPs = 10.0.0.0/8
    """.trimIndent()

    @Test
    fun plainWireGuardConfigIsValidAndNotAmnezia() {
        val summary = WireGuardConfigSupport.summarize(plainWireGuard)
        assertNull(summary.error)
        assertEquals(1, summary.peerCount)
        assertFalse(summary.isAmnezia)
    }

    @Test
    fun amneziaConfigIsDetectedWithAllPeersCounted() {
        val summary = WireGuardConfigSupport.summarize(amnezia)
        assertNull(summary.error)
        assertEquals(2, summary.peerCount)
        assertTrue(summary.isAmnezia)
    }

    @Test
    fun emptyAndSectionlessConfigsAreRejected() {
        assertEquals("Configuration is empty", WireGuardConfigSupport.summarize("  ").error)
        assertEquals("Missing [Interface] section", WireGuardConfigSupport.summarize("[Peer]").error)
    }

    @Test
    fun missingKeysAreRejected() {
        val noPrivate = plainWireGuard.replace("PrivateKey", "NotAKey")
        assertEquals("Missing PrivateKey in [Interface]", WireGuardConfigSupport.summarize(noPrivate).error)

        val noEndpoint = plainWireGuard.replace("Endpoint", "NotEndpoint")
        assertEquals("Missing Endpoint in [Peer]", WireGuardConfigSupport.summarize(noEndpoint).error)

        val noPeer = plainWireGuard.substringBefore("[Peer]")
        assertEquals("Missing [Peer] section", WireGuardConfigSupport.summarize(noPeer).error)
    }

    @Test
    fun suggestedNameComesFromFileNameOnly() {
        assertEquals("office-awg", WireGuardConfigSupport.suggestedName("office-awg.conf"))
        assertEquals("office-awg", WireGuardConfigSupport.suggestedName("/storage/emulated/0/office-awg.conf"))
        assertEquals("", WireGuardConfigSupport.suggestedName(null))
    }
}

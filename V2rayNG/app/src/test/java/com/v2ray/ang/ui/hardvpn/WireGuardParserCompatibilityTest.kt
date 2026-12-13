package com.v2ray.ang.ui.hardvpn

import org.amnezia.awg.config.BadConfigException
import org.amnezia.awg.config.Config
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream

/**
 * Parser compatibility against the genuine AmneziaWG engine parser
 * (org.amnezia.awg.config.Config from the pinned tunnel AAR): imported
 * configurations are validated by this exact parser before saving, and no
 * AmneziaWG parameter may be dropped on the way through.
 */
class WireGuardParserCompatibilityTest {

    private fun parse(text: String): Config =
        Config.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))

    private val amneziaConfig = """
        [Interface]
        PrivateKey = AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKK0=
        Address = 10.0.0.2/32
        DNS = 1.1.1.1
        Jc = 4
        Jmin = 40
        Jmax = 70
        S1 = 15
        S2 = 16
        H1 = 123456789
        H2 = 234567890
        H3 = 345678901
        H4 = 456789012

        [Peer]
        PublicKey = ZZZZYYYYXXXXWWWWVVVVUUUUTTTTSSSSRRRRQQQQPP0=
        Endpoint = vpn.example.com:51820
        AllowedIPs = 0.0.0.0/0
        PersistentKeepalive = 25
    """.trimIndent()

    @Test
    fun amneziaParametersSurviveParseAndSerialize() {
        val config = parse(amneziaConfig)
        assertEquals(1, config.peers.size)
        val quick = config.toAwgQuickString()
        for (expected in listOf(
            "Jc = 4", "Jmin = 40", "Jmax = 70",
            "S1 = 15", "S2 = 16",
            "H1 = 123456789", "H2 = 234567890", "H3 = 345678901", "H4 = 456789012",
        )) {
            assertTrue(quick.contains(expected), "missing after round-trip: $expected")
        }
        // Re-parsing the serialized form must be stable.
        assertEquals(config, parse(quick))
    }

    @Test
    fun plainWireGuardConfigParses() {
        val plain = amneziaConfig.lines()
            .filterNot { it.trim().matches(Regex("(Jc|Jmin|Jmax|S1|S2|H1|H2|H3|H4) = .*")) }
            .joinToString("\n")
        val config = parse(plain)
        assertEquals(1, config.peers.size)
    }

    @Test
    fun invalidConfigsAreRejectedByTheEngineParser() {
        assertThrows(BadConfigException::class.java) {
            parse("[Interface]\nAddress = 10.0.0.2/32\n")
        }
        assertThrows(Exception::class.java) {
            parse("[Interface]\nPrivateKey = not-a-key\n[Peer]\nPublicKey = x\n")
        }
    }
}

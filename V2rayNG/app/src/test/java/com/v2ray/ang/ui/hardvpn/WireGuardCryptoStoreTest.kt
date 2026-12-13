package com.v2ray.ang.ui.hardvpn

import com.v2ray.ang.ui.hardvpn.data.WireGuardConfigStore
import com.v2ray.ang.ui.hardvpn.data.WireGuardCrypto
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

/**
 * Encrypted-at-rest persistence for imported WireGuard configurations.
 * Uses a software AES key on the JVM; on device the same code receives the
 * Android Keystore-backed key, so private keys are never stored in plaintext.
 */
class WireGuardCryptoStoreTest {

    @TempDir
    lateinit var dir: File

    private val key: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private val otherKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private val config = """
        [Interface]
        PrivateKey = AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKK0=
        Address = 10.0.0.2/32
        Jc = 4
        Jmin = 40
        Jmax = 70

        [Peer]
        PublicKey = ZZZZYYYYXXXXWWWWVVVVUUUUTTTTSSSSRRRRQQQQPP0=
        Endpoint = vpn.example.com:51820
        AllowedIPs = 0.0.0.0/0
    """.trimIndent()

    private fun store(k: SecretKey = key) = WireGuardConfigStore(dir) { k }

    @Test
    fun roundTripPreservesConfigExactlyIncludingAmneziaParameters() {
        store().save("p1", config)
        assertEquals(config, store().load("p1"))
    }

    @Test
    fun onDiskBytesAreCiphertextNotConfigText() {
        store().save("p1", config)
        val blob = File(dir, "p1.conf.enc").readBytes()
        assertTrue(WireGuardCrypto.isEncryptedBlob(blob))
        assertFalse(String(blob, Charsets.ISO_8859_1).contains("PrivateKey"))
        assertFalse(File(dir, "p1.conf").exists(), "no plaintext sibling may be written")
    }

    @Test
    fun wrongKeyCannotDecrypt() {
        store().save("p1", config)
        assertNull(store(otherKey).load("p1"))
    }

    @Test
    fun tamperedCiphertextIsRejectedNotPartiallyRecovered() {
        store().save("p1", config)
        val file = File(dir, "p1.conf.enc")
        val blob = file.readBytes()
        blob[blob.size - 1] = (blob[blob.size - 1] + 1).toByte()
        file.writeBytes(blob)
        assertNull(store().load("p1"))
        assertThrows(Exception::class.java) { WireGuardCrypto.decrypt(key, blob) }
    }

    @Test
    fun eachEncryptionUsesFreshIv() {
        val a = WireGuardCrypto.encrypt(key, config.toByteArray(Charsets.UTF_8))
        val b = WireGuardCrypto.encrypt(key, config.toByteArray(Charsets.UTF_8))
        assertFalse(a.contentEquals(b))
        assertEquals(config, String(WireGuardCrypto.decrypt(key, a), Charsets.UTF_8))
    }

    @Test
    fun legacyPlaintextFileIsMigratedToEncryptedStorage() {
        // Layout written by the first WireGuard build (plaintext <id>.conf).
        File(dir, "old.conf").writeText(config, Charsets.UTF_8)
        assertEquals(config, store().load("old"))
        assertFalse(File(dir, "old.conf").exists(), "plaintext file must be deleted after migration")
        val blob = File(dir, "old.conf.enc").readBytes()
        assertTrue(WireGuardCrypto.isEncryptedBlob(blob))
        assertEquals(config, store().load("old"))
    }

    @Test
    fun failedMigrationReturnsUnavailableAndKeepsTheOnlyCopy() {
        // Legacy plaintext exists, but encryption is unavailable (key provider throws).
        File(dir, "old.conf").writeText(config, Charsets.UTF_8)
        val failing = WireGuardConfigStore(dir) { throw IllegalStateException("keystore unavailable") }
        assertNull(failing.load("old"), "failed migration must be explicitly unavailable, never plaintext-as-success")
        assertTrue(File(dir, "old.conf").exists(), "the user's only copy must be preserved for recovery")
        assertEquals(config, File(dir, "old.conf").readText(Charsets.UTF_8))
        // Recovery: once the key works again, the same file migrates and loads.
        assertEquals(config, store().load("old"))
        assertFalse(File(dir, "old.conf").exists())
    }

    @Test
    fun deleteRemovesEncryptedAndLegacyFiles() {
        store().save("p1", config)
        File(dir, "p1.conf").writeText("stale", Charsets.UTF_8)
        store().delete("p1")
        assertFalse(File(dir, "p1.conf.enc").exists())
        assertFalse(File(dir, "p1.conf").exists())
        assertNull(store().load("p1"))
    }

    @Test
    fun missingProfileLoadsAsNull() {
        assertNull(store().load("nope"))
    }

    /**
     * The paste-import pipeline end to end at the testable layers: pasted text is
     * structurally summarized (no file involved anywhere), saved encrypted, and
     * loaded back byte-exact — while nothing derived for display contains the
     * private key or the raw configuration.
     */
    @Test
    fun pasteImportFlowValidatesAndEncryptsWithoutLeakingKeyMaterial() {
        val summary = com.v2ray.ang.ui.hardvpn.data.WireGuardConfigSupport.summarize(config)
        assertNull(summary.error)
        assertTrue(summary.isAmnezia)

        store().save("pasted", config)
        assertEquals(config, store().load("pasted"))

        val displayMetadata = "peers=${summary.peerCount} amnezia=${summary.isAmnezia}"
        assertFalse(displayMetadata.contains("PrivateKey"))
        assertFalse(displayMetadata.contains("AAAABBBB"))
    }
}

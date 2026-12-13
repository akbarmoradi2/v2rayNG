package com.v2ray.ang.ui.hardvpn.data

import java.io.File
import javax.crypto.SecretKey

/**
 * Encrypted-at-rest storage for imported WireGuard configuration texts.
 *
 * Configurations contain private keys, so the on-disk file (`<id>.conf.enc`)
 * only ever holds [WireGuardCrypto] ciphertext produced with the
 * Keystore-backed key supplied by [keyProvider]. Kept Android-free (the key
 * arrives as a plain [SecretKey]) so persistence and legacy migration are
 * unit-testable on the JVM.
 *
 * Migration: the first HardVPN WireGuard build stored plaintext `<id>.conf`
 * files. When such a file is loaded, it is transparently re-encrypted and the
 * plaintext copy deleted; a file that is neither valid ciphertext nor a
 * recognizable legacy configuration is reported as unavailable.
 */
class WireGuardConfigStore(
    private val dir: File,
    private val keyProvider: () -> SecretKey,
) {
    private fun encryptedFile(id: String) = File(dir, "$id.conf.enc")
    private fun legacyFile(id: String) = File(dir, "$id.conf")

    fun save(id: String, configText: String) {
        dir.mkdirs()
        val blob = WireGuardCrypto.encrypt(keyProvider(), configText.toByteArray(Charsets.UTF_8))
        val target = encryptedFile(id)
        val temp = File(dir, "$id.tmp")
        temp.writeBytes(blob)
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        legacyFile(id).delete()
    }

    /**
     * Returns the decrypted configuration text, or null when no readable
     * configuration exists. A corrupted/tampered encrypted file yields null —
     * never partial or substituted content.
     */
    fun load(id: String): String? {
        val enc = encryptedFile(id)
        if (enc.isFile) {
            val blob = try {
                enc.readBytes()
            } catch (e: Exception) {
                return null
            }
            if (!WireGuardCrypto.isEncryptedBlob(blob)) return null
            return try {
                String(WireGuardCrypto.decrypt(keyProvider(), blob), Charsets.UTF_8)
            } catch (e: Exception) {
                null
            }
        }
        val legacy = legacyFile(id)
        if (legacy.isFile) {
            val text = try {
                legacy.readText(Charsets.UTF_8)
            } catch (e: Exception) {
                return null
            }
            if (!text.contains("[Interface]")) return null
            // One-time migration of the plaintext file to encrypted storage.
            try {
                save(id, text)
            } catch (e: Exception) {
                // Keep returning the text this once; migration retried next load.
            }
            return text
        }
        return null
    }

    fun delete(id: String) {
        encryptedFile(id).delete()
        legacyFile(id).delete()
    }
}

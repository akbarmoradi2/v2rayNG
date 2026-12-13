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
 * files. When such a file is loaded, it is re-encrypted and the plaintext copy
 * deleted — but only after the encrypted write has succeeded. If encryption
 * or persistence fails, [load] returns null (explicitly unavailable) and the
 * legacy plaintext file is **kept on disk untouched**: it is the user's only
 * copy, so it is never deleted on a failed migration, and its contents are
 * never handed to the normal application flow as if migration had succeeded.
 * The next load retries the migration (e.g. once the Keystore is available
 * again), so recovery needs no user action beyond retrying.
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
            // Only a successful encrypted write (which also deletes the legacy
            // file) makes the configuration available; on any failure the
            // result is explicitly unavailable and the legacy copy is kept
            // untouched on disk for a later retry — never silently used.
            return try {
                save(id, text)
                text
            } catch (e: Exception) {
                null
            }
        }
        return null
    }

    fun delete(id: String) {
        encryptedFile(id).delete()
        legacyFile(id).delete()
    }
}

package com.self.couplelocator.data

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object Crypto {

    private const val ITERATIONS = 120_000
    private const val KEY_BITS = 256

    private var cachedKey: SecretKeySpec? = null
    private var cachedId: String? = null

    @Synchronized
    private fun key(passphrase: String, salt: String): SecretKeySpec {
        val id = "$passphrase\u0000$salt"
        val existing = cachedKey
        if (existing != null && cachedId == id) {
            return existing
        }
        val spec = PBEKeySpec(
            passphrase.toCharArray(),
            salt.toByteArray(Charsets.UTF_8),
            ITERATIONS,
            KEY_BITS
        )
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val derived = SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        cachedKey = derived
        cachedId = id
        return derived
    }

    fun encrypt(plain: String, passphrase: String, salt: String): String {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(iv + cipherText, Base64.NO_WRAP)
    }

    fun decrypt(payload: String, passphrase: String, salt: String): String? = try {
        val all = Base64.decode(payload.trim(), Base64.NO_WRAP)
        if (all.size < 13) {
            null
        } else {
            val iv = all.copyOfRange(0, 12)
            val cipherText = all.copyOfRange(12, all.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }
    } catch (e: Exception) {
        null
    }
}

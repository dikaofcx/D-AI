package com.example.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object SecretRedactor {
    private val keyPattern = Regex("""(sk-[A-Za-z0-9_\-]{8,}|AIza[A-Za-z0-9_\-]{12,}|Bearer\s+[A-Za-z0-9_\-\.]{8,}|x-api-key[:=]\s*[^\s,;]+)""", RegexOption.IGNORE_CASE)

    fun redact(input: String): String {
        return keyPattern.replace(input) { "[REDACTED_SECRET]" }
    }

    fun maskKeyHint(apiKey: String): String {
        val trimmed = apiKey.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.length <= 4) return "••••"
        return "••••••••" + trimmed.takeLast(4)
    }
}

class KeystoreCryptoManager {
    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "dai_master_secret_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }

    private fun getOrCreateKey(): SecretKey? {
        return try {
            val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            generator.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    fun encrypt(plaintext: String): String {
        if (plaintext.isEmpty()) return ""
        val key = getOrCreateKey()
            ?: return "PLAIN_JVM_FALLBACK:" + Base64.encodeToString(
                plaintext.toByteArray(StandardCharsets.UTF_8),
                Base64.NO_WRAP
            )

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))
        val ivB64 = Base64.encodeToString(iv, Base64.NO_WRAP)
        val dataB64 = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        return "KS_GCM:$ivB64:$dataB64"
    }

    fun decrypt(payload: String): String {
        if (payload.isBlank()) return ""
        if (payload.startsWith("PLAIN_JVM_FALLBACK:")) {
            val raw = payload.removePrefix("PLAIN_JVM_FALLBACK:")
            return String(Base64.decode(raw, Base64.NO_WRAP), StandardCharsets.UTF_8)
        }
        if (!payload.startsWith("KS_GCM:")) return ""
        val parts = payload.split(":")
        if (parts.size != 3) return ""
        val key = getOrCreateKey() ?: return ""
        return try {
            val iv = Base64.decode(parts[1], Base64.NO_WRAP)
            val ciphertext = Base64.decode(parts[2], Base64.NO_WRAP)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(ciphertext), StandardCharsets.UTF_8)
        } catch (_: Throwable) {
            ""
        }
    }
}

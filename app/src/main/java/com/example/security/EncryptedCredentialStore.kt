package com.example.security

import android.content.Context
import android.content.SharedPreferences

class EncryptedCredentialStore(
    context: Context,
    private val cryptoManager: KeystoreCryptoManager = KeystoreCryptoManager()
) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("dai_secure_vault", Context.MODE_PRIVATE)

    fun saveSecret(secretRef: String, plaintextSecret: String) {
        if (secretRef.isBlank()) return
        if (plaintextSecret.isBlank()) {
            deleteSecret(secretRef)
            return
        }
        val encrypted = cryptoManager.encrypt(plaintextSecret.trim())
        prefs.edit().putString(secretRef, encrypted).apply()
    }

    fun readSecret(secretRef: String): String {
        if (secretRef.isBlank()) return ""
        val encrypted = prefs.getString(secretRef, null) ?: return ""
        return cryptoManager.decrypt(encrypted)
    }

    fun hasSecret(secretRef: String): Boolean {
        return readSecret(secretRef).isNotBlank()
    }

    fun deleteSecret(secretRef: String) {
        if (secretRef.isBlank()) return
        prefs.edit().remove(secretRef).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }
}

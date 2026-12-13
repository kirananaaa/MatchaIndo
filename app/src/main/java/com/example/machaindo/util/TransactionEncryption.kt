package com.example.machaindo.util

import android.util.Base64
import com.example.machaindo.BuildConfig
import com.google.gson.Gson
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

data class EncryptedPayload(
    val algorithm: String,
    val iv: String,
    val encrypted_payload: String
)

object TransactionEncryption {
    private const val AES_TRANSFORMATION = "AES/CBC/PKCS5Padding"
    private val gson = Gson()

    fun encryptJson(value: Any): EncryptedPayload {
        val keyBytes = BuildConfig.TRANSACTION_AES_KEY.toByteArray(Charsets.UTF_8)
        require(keyBytes.size == 32) { "Transaction AES key must be exactly 32 bytes" }

        val iv = ByteArray(16)
        SecureRandom().nextBytes(iv)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(
            Cipher.ENCRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(iv)
        )

        val plaintext = gson.toJson(value).toByteArray(Charsets.UTF_8)
        val ciphertext = cipher.doFinal(plaintext)
        return EncryptedPayload(
            algorithm = "AES-256-CBC/PKCS5Padding",
            iv = Base64.encodeToString(iv, Base64.NO_WRAP),
            encrypted_payload = Base64.encodeToString(ciphertext, Base64.NO_WRAP)
        )
    }

    fun decryptPayload(payload: EncryptedPayload): String {
        val keyBytes = BuildConfig.TRANSACTION_AES_KEY.toByteArray(Charsets.UTF_8)
        require(keyBytes.size == 32) { "Transaction AES key must be exactly 32 bytes" }

        val iv = Base64.decode(payload.iv, Base64.NO_WRAP)
        val ciphertext = Base64.decode(payload.encrypted_payload, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(AES_TRANSFORMATION)
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(keyBytes, "AES"),
            IvParameterSpec(iv)
        )
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }
}

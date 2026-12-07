package com.poixtig.melo.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.poixtig.melo.data.model.MusicSource
import com.poixtig.melo.diag.MeloDiagnostics
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredCredentials(
    val cookie: String = "",
    val refreshToken: String = "",
    val developerToken: String = "",
    val mediaUserToken: String = "",
    val userId: String = "",
    val nickname: String = "",
    val avatarUrl: String = "",
    val vipLabel: String = "",
    val lastRefreshMs: Long = 0L
)

class MeloVault(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("melo_secure_vault_v1", Context.MODE_PRIVATE)
    private val keyAlias = "melo_tv_aes256_gcm_v1"

    private fun getOrCreateKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        gen.init(spec)
        return gen.generateKey()
    }

    private fun encrypt(plain: String): String {
        if (plain.isEmpty()) return ""
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(1 + iv.size + ct.size)
            combined[0] = iv.size.toByte()
            System.arraycopy(iv, 0, combined, 1, iv.size)
            System.arraycopy(ct, 0, combined, 1 + iv.size, ct.size)
            "v1:" + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (e: Exception) {
            MeloDiagnostics.log("VAULT", "Encrypt fallback: ${e.message}")
            "raw:" + Base64.encodeToString(plain.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    private fun decrypt(encoded: String?): String {
        if (encoded.isNullOrEmpty()) return ""
        return try {
            when {
                encoded.startsWith("v1:") -> {
                    val bytes = Base64.decode(encoded.removePrefix("v1:"), Base64.NO_WRAP)
                    val ivLen = bytes[0].toInt() and 0xFF
                    val iv = bytes.copyOfRange(1, 1 + ivLen)
                    val ct = bytes.copyOfRange(1 + ivLen, bytes.size)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                    cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(128, iv))
                    String(cipher.doFinal(ct), Charsets.UTF_8)
                }
                encoded.startsWith("raw:") -> {
                    String(Base64.decode(encoded.removePrefix("raw:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> ""
            }
        } catch (e: Exception) {
            MeloDiagnostics.log("VAULT", "Decrypt failed: ${e.message}")
            ""
        }
    }

    fun save(source: MusicSource, creds: StoredCredentials) {
        val p = source.id
        prefs.edit()
            .putString("${p}_cookie", encrypt(creds.cookie))
            .putString("${p}_refresh", encrypt(creds.refreshToken))
            .putString("${p}_devtok", encrypt(creds.developerToken))
            .putString("${p}_mutok", encrypt(creds.mediaUserToken))
            .putString("${p}_uid", creds.userId)
            .putString("${p}_nick", creds.nickname)
            .putString("${p}_avatar", creds.avatarUrl)
            .putString("${p}_vip", creds.vipLabel)
            .putLong("${p}_refreshed", creds.lastRefreshMs)
            .apply()
        MeloDiagnostics.log("VAULT", "Saved encrypted credentials for ${source.id} (uid=${creds.userId})")
    }

    fun load(source: MusicSource): StoredCredentials {
        val p = source.id
        return StoredCredentials(
            cookie = decrypt(prefs.getString("${p}_cookie", null)),
            refreshToken = decrypt(prefs.getString("${p}_refresh", null)),
            developerToken = decrypt(prefs.getString("${p}_devtok", null)),
            mediaUserToken = decrypt(prefs.getString("${p}_mutok", null)),
            userId = prefs.getString("${p}_uid", "") ?: "",
            nickname = prefs.getString("${p}_nick", "") ?: "",
            avatarUrl = prefs.getString("${p}_avatar", "") ?: "",
            vipLabel = prefs.getString("${p}_vip", "") ?: "",
            lastRefreshMs = prefs.getLong("${p}_refreshed", 0L)
        )
    }

    fun clear(source: MusicSource) {
        val p = source.id
        prefs.edit()
            .remove("${p}_cookie")
            .remove("${p}_refresh")
            .remove("${p}_devtok")
            .remove("${p}_mutok")
            .remove("${p}_uid")
            .remove("${p}_nick")
            .remove("${p}_avatar")
            .remove("${p}_vip")
            .remove("${p}_refreshed")
            .apply()
        MeloDiagnostics.log("VAULT", "Cleared credentials for ${source.id}")
    }
}

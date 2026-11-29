package com.kosh.budget.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Things that must never sit in plain text: the app PIN and the passwords of statement PDFs.
 * Stored with Android's encrypted preferences (key kept in the phone's hardware-backed keystore),
 * and left out of backups and cloud copies.
 */
class SecretStore(context: Context) {
    private val prefs: SharedPreferences? = try {
        val key = MasterKey.Builder(context.applicationContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
        EncryptedSharedPreferences.create(
            context.applicationContext,
            FILE,
            key,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        null
    }

    /** False when the phone's secure storage could not be opened; nothing is remembered then. */
    val available: Boolean get() = prefs != null

    // ---- Statement PDF passwords, one per account ----

    fun pdfPassword(accountId: Long): String? = prefs?.getString("pdf_$accountId", null)

    fun setPdfPassword(accountId: Long, password: String) {
        prefs?.edit()?.putString("pdf_$accountId", password)?.apply()
    }

    fun removePdfPassword(accountId: Long) {
        prefs?.edit()?.remove("pdf_$accountId")?.apply()
    }

    /** All remembered passwords as account id -> password. */
    fun allPdfPasswords(): Map<Long, String> {
        val p = prefs ?: return emptyMap()
        val out = LinkedHashMap<Long, String>()
        for ((k, v) in p.all) {
            if (k.startsWith("pdf_") && v is String) {
                k.removePrefix("pdf_").toLongOrNull()?.let { out[it] = v }
            }
        }
        return out
    }

    // ---- App PIN ----

    fun hasPin(): Boolean = prefs?.getString("pin", null) != null

    fun pinLength(): Int = prefs?.getInt("pin_len", 4) ?: 4

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(pin, salt)
        prefs?.edit()
            ?.putString("pin", Base64.encodeToString(salt, Base64.NO_WRAP) + ":" + Base64.encodeToString(hash, Base64.NO_WRAP))
            ?.putInt("pin_len", pin.length)
            ?.apply()
    }

    fun clearPin() {
        prefs?.edit()?.remove("pin")?.remove("pin_len")?.apply()
    }

    fun verifyPin(pin: String): Boolean {
        val stored = prefs?.getString("pin", null) ?: return false
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = Base64.decode(parts[0], Base64.NO_WRAP)
        val expected = Base64.decode(parts[1], Base64.NO_WRAP)
        return MessageDigest.isEqual(expected, hashPin(pin, salt))
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    companion object {
        const val FILE = "kosh_secrets"
    }
}

package com.example.applocker

import android.content.SharedPreferences
import android.graphics.Rect
import android.text.method.HideReturnsTransformationMethod
import android.text.method.TransformationMethod
import android.util.Base64
import android.view.View
import android.widget.EditText
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Menyimpan password sebagai hash (PBKDF2 + salt acak), bukan teks asli.
 * Juga membatasi percobaan salah: 5x salah -> dikunci 5 menit.
 */
object Credentials {
    private const val K_HASH = "pw_hash"
    private const val K_SALT = "pw_salt"
    private const val K_EMAIL = "reg_email"
    private const val K_FAILS = "pw_fails"
    private const val K_LOCK_UNTIL = "pw_lock_until"
    private const val ITERATIONS = 50_000
    private const val MAX_FAILS = 5
    private const val LOCK_MS = 5 * 60 * 1000L

    fun isRegistered(p: SharedPreferences): Boolean = p.contains(K_HASH) && p.contains(K_SALT)

    fun email(p: SharedPreferences): String = p.getString(K_EMAIL, "") ?: ""

    fun saveEmail(p: SharedPreferences, email: String) {
        p.edit().putString(K_EMAIL, email.trim()).apply()
    }

    /** nama@gmail.com -> n***@gmail.com */
    fun maskedEmail(email: String): String {
        val at = email.indexOf('@')
        if (at <= 0) return email
        return email.substring(0, 1) + "***" + email.substring(at)
    }

    fun setPassword(p: SharedPreferences, password: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        p.edit()
            .putString(K_SALT, enc(salt))
            .putString(K_HASH, enc(hash(password, salt)))
            .putInt(K_FAILS, 0)
            .putLong(K_LOCK_UNTIL, 0L)
            .apply()
    }

    fun check(p: SharedPreferences, password: String): Boolean {
        val salt = dec(p.getString(K_SALT, null) ?: return false)
        val expected = dec(p.getString(K_HASH, null) ?: return false)
        return MessageDigest.isEqual(expected, hash(password, salt))
    }

    fun lockRemainingMs(p: SharedPreferences): Long =
        (p.getLong(K_LOCK_UNTIL, 0L) - System.currentTimeMillis()).coerceAtLeast(0L)

    fun registerFailure(p: SharedPreferences) {
        val fails = p.getInt(K_FAILS, 0) + 1
        if (fails >= MAX_FAILS) {
            p.edit()
                .putInt(K_FAILS, 0)
                .putLong(K_LOCK_UNTIL, System.currentTimeMillis() + LOCK_MS)
                .apply()
        } else {
            p.edit().putInt(K_FAILS, fails).apply()
        }
    }

    fun clearFailures(p: SharedPreferences) {
        p.edit().putInt(K_FAILS, 0).putLong(K_LOCK_UNTIL, 0L).apply()
    }

    private fun hash(password: String, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, ITERATIONS, 256)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    private fun enc(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    private fun dec(s: String): ByteArray = Base64.decode(s, Base64.NO_WRAP)
}

/** Menampilkan setiap karakter sebagai bintang (*). */
class AsteriskTransformation : TransformationMethod {
    override fun getTransformation(source: CharSequence?, view: View?): CharSequence =
        Stars(source ?: "")

    override fun onFocusChanged(
        view: View?, sourceText: CharSequence?, focused: Boolean,
        direction: Int, previouslyFocusedRect: Rect?
    ) {
    }

    private class Stars(private val src: CharSequence) : CharSequence {
        override val length: Int get() = src.length
        override fun get(index: Int): Char = '*'
        override fun subSequence(startIndex: Int, endIndex: Int): CharSequence =
            Stars(src.subSequence(startIndex, endIndex))

        override fun toString(): String = "*".repeat(src.length)
    }
}

/** masked = true -> bintang; masked = false -> tampilkan teks asli. */
fun EditText.setMasked(masked: Boolean) {
    transformationMethod =
        if (masked) AsteriskTransformation() else HideReturnsTransformationMethod.getInstance()
    setSelection(text.length)
}

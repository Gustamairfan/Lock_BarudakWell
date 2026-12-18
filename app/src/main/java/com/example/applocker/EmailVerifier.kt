package com.example.applocker

import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.SecureRandom

/**
 * Mengirim kode verifikasi ke email orang tua lewat Google Apps Script milik orang tua sendiri.
 * Panduan membuat skripnya ada di file EmailScript.gs.
 */
object EmailVerifier {

    // TEMPEL alamat Web App Apps Script di sini, contoh:
    //"https://script.google.com/macros/s/AKfycbyx3routIOzHRqcic8oHvjIPJrSchqjWDNosypJorgzFsryJC7E0Bx8fsOfWd0LwdmiZg/exec"
    const val SCRIPT_URL = "https://script.google.com/macros/s/AKfycbyx3routIOzHRqcic8oHvjIPJrSchqjWDNosypJorgzFsryJC7E0Bx8fsOfWd0LwdmiZg/exec"

    enum class Result { OK, MISMATCH, ERROR }

    fun isConfigured(): Boolean = SCRIPT_URL.startsWith("https://script.google.com/macros/")

    /** Kode 6 digit acak. */
    fun newCode(): String = "%06d".format(SecureRandom().nextInt(1_000_000))

    /** Hasilnya dikembalikan di main thread. */
    fun send(email: String, code: String, onResult: (Result) -> Unit) {
        val main = Handler(Looper.getMainLooper())
        Thread {
            val result = try {
                val url = URL(
                    SCRIPT_URL + "?email=" + URLEncoder.encode(email, "UTF-8") + "&code=" + code
                )
                val conn = url.openConnection() as HttpURLConnection
                conn.connectTimeout = 15000
                conn.readTimeout = 20000
                conn.instanceFollowRedirects = true
                val body = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                conn.disconnect()
                when {
                    body.startsWith("OK") -> Result.OK
                    body.startsWith("MISMATCH") -> Result.MISMATCH
                    else -> Result.ERROR
                }
            } catch (e: Exception) {
                Result.ERROR
            }
            main.post { onResult(result) }
        }.start()
    }
}

package com.example.applocker

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Patterns
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

/**
 * Dipakai untuk dua hal:
 * - Pendaftaran pertama kali (email Google + password)
 * - Ganti / lupa password (wajib verifikasi kode lewat email terdaftar)
 */
class SetupActivity : AppCompatActivity() {

    companion object {
        const val EXTRA_RESET = "reset"
        private const val CODE_VALID_MS = 10 * 60 * 1000L
        private const val RESEND_DELAY_MS = 30 * 1000L
        private const val MAX_ATTEMPTS = 5
        private const val MIN_PASSWORD = 6
    }

    private val prefs by lazy { getSharedPreferences("locker_prefs", MODE_PRIVATE) }
    private val handler = Handler(Looper.getMainLooper())

    private var isReset = false
    private var verified = false
    private var pendingCode: String? = null
    private var codeExpiry = 0L
    private var attempts = 0

    private lateinit var etEmail: EditText
    private lateinit var btnSendCode: Button
    private lateinit var llCode: LinearLayout
    private lateinit var etCode: EditText
    private lateinit var btnVerify: Button
    private lateinit var llPassword: LinearLayout
    private lateinit var etPass1: EditText
    private lateinit var etPass2: EditText
    private lateinit var cbShow: CheckBox
    private lateinit var btnSave: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)

        isReset = intent.getBooleanExtra(EXTRA_RESET, false) && Credentials.isRegistered(prefs)

        etEmail = findViewById(R.id.etEmail)
        btnSendCode = findViewById(R.id.btnSendCode)
        llCode = findViewById(R.id.llCode)
        etCode = findViewById(R.id.etCode)
        btnVerify = findViewById(R.id.btnVerify)
        llPassword = findViewById(R.id.llPassword)
        etPass1 = findViewById(R.id.etPass1)
        etPass2 = findViewById(R.id.etPass2)
        cbShow = findViewById(R.id.cbShow)
        btnSave = findViewById(R.id.btnSave)

        val tvTitle = findViewById<TextView>(R.id.tvSetupTitle)
        val tvInfo = findViewById<TextView>(R.id.tvSetupInfo)

        if (isReset) {
            tvTitle.text = "Ganti Password"
            tvInfo.text = "Untuk keamanan, kode verifikasi akan dikirim ke email yang terdaftar. " +
                    "Password baru hanya bisa dibuat setelah kode benar."
            etEmail.setText(Credentials.email(prefs))
            etEmail.isEnabled = false
        } else {
            tvTitle.text = "Pendaftaran Orang Tua"
            tvInfo.text = "Daftarkan akun Google orang tua. Akun ini dipakai untuk verifikasi " +
                    "jika password suatu saat ingin diganti."
        }

        // Password tampil sebagai bintang; kotak centang untuk menampakkannya
        etPass1.setMasked(true)
        etPass2.setMasked(true)
        cbShow.setOnCheckedChangeListener { _, checked ->
            etPass1.setMasked(!checked)
            etPass2.setMasked(!checked)
        }

        btnSendCode.setOnClickListener { sendCode() }
        btnVerify.setOnClickListener { verifyCode() }
        btnSave.setOnClickListener { savePassword() }
    }

    private fun sendCode() {
        val email = etEmail.text.toString().trim()
        if (!Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
            etEmail.error = "Email tidak valid"
            return
        }
        if (!EmailVerifier.isConfigured()) {
            Toast.makeText(
                this,
                "Alamat skrip verifikasi belum diisi di EmailVerifier.kt",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val code = EmailVerifier.newCode()
        btnSendCode.isEnabled = false
        btnSendCode.text = "Mengirim..."

        EmailVerifier.send(email, code) { result ->
            if (isFinishing) return@send
            when (result) {
                EmailVerifier.Result.OK -> {
                    pendingCode = code
                    codeExpiry = System.currentTimeMillis() + CODE_VALID_MS
                    attempts = 0
                    llCode.visibility = View.VISIBLE
                    etCode.text.clear()
                    etCode.requestFocus()
                    btnSendCode.text = "Kirim ulang kode"
                    Toast.makeText(this, "Kode dikirim. Cek email (juga folder Spam).", Toast.LENGTH_LONG).show()
                    handler.postDelayed({ btnSendCode.isEnabled = true }, RESEND_DELAY_MS)
                }
                EmailVerifier.Result.MISMATCH -> {
                    etEmail.error = "Email ini bukan pemilik skrip verifikasi"
                    btnSendCode.text = "Kirim Kode Verifikasi"
                    btnSendCode.isEnabled = true
                }
                EmailVerifier.Result.ERROR -> {
                    Toast.makeText(this, "Gagal mengirim kode. Periksa koneksi internet.", Toast.LENGTH_LONG).show()
                    btnSendCode.text = "Kirim Kode Verifikasi"
                    btnSendCode.isEnabled = true
                }
            }
        }
    }

    private fun verifyCode() {
        val code = pendingCode
        if (code == null || System.currentTimeMillis() > codeExpiry) {
            pendingCode = null
            Toast.makeText(this, "Kode kedaluwarsa. Kirim ulang kode.", Toast.LENGTH_LONG).show()
            return
        }

        attempts++
        if (etCode.text.toString().trim() == code) {
            verified = true
            pendingCode = null
            llCode.visibility = View.GONE
            btnSendCode.visibility = View.GONE
            etEmail.isEnabled = false
            llPassword.visibility = View.VISIBLE
            etPass1.requestFocus()
        } else if (attempts >= MAX_ATTEMPTS) {
            pendingCode = null
            Toast.makeText(this, "Terlalu banyak salah. Minta kode baru.", Toast.LENGTH_LONG).show()
        } else {
            etCode.error = "Kode salah"
        }
    }

    private fun savePassword() {
        if (!verified) return

        val p1 = etPass1.text.toString()
        val p2 = etPass2.text.toString()
        when {
            p1.length < MIN_PASSWORD ->
                etPass1.error = "Minimal $MIN_PASSWORD karakter"
            p1 != p2 ->
                etPass2.error = "Password tidak sama"
            else -> {
                if (!isReset) Credentials.saveEmail(prefs, etEmail.text.toString())
                Credentials.setPassword(prefs, p1)
                Toast.makeText(this, "Password tersimpan", Toast.LENGTH_SHORT).show()
                if (!isReset) {
                    startActivity(Intent(this, MainActivity::class.java))
                }
                finish()
            }
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}

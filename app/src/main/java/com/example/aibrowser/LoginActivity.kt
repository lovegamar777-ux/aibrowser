package com.rugnath.aibrowser

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var signInButton: MaterialButton
    private lateinit var continueButton: MaterialButton
    private lateinit var statusText: TextView
    private val authManager = AuthManager()
    private var isBusy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_login)
        signInButton = findViewById(R.id.sign_in_button)
        continueButton = findViewById(R.id.continue_button)
        statusText = findViewById(R.id.login_status)

        signInButton.setOnClickListener { beginSignIn() }
        continueButton.setOnClickListener { openBrowser() }

        if (authManager.isSignedIn()) beginSignIn()
    }

    private fun beginSignIn() {
        if (isBusy) return
        setBusy(true)
        statusText.visibility = View.GONE

        lifecycleScope.launch {
            try {
                authManager.signInOrSyncProfile(this@LoginActivity)
                openBrowser()
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                showError(error.localizedMessage ?: "Unable to sign in. Please try again.")
            }
        }
    }

    private fun showError(message: String) {
        setBusy(false)
        statusText.text = message
        statusText.visibility = View.VISIBLE
    }

    private fun setBusy(busy: Boolean) {
        isBusy = busy
        signInButton.isEnabled = !busy
        continueButton.isEnabled = !busy
        signInButton.text = if (busy) "Please wait…" else if (authManager.isSignedIn()) {
            "Retry profile sync"
        } else {
            "Continue with Google"
        }
    }

    private fun openBrowser() {
        startActivity(Intent(this, MainActivity::class.java))
        finish()
    }
}

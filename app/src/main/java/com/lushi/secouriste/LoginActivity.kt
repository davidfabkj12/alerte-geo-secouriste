package com.lushi.secouriste

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.lifecycleScope
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.data.repository.AuthRepository
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.databinding.ActivityLoginBinding
import kotlinx.coroutines.launch

class LoginActivity : AppCompatActivity() {

    private lateinit var binding: ActivityLoginBinding
    private lateinit var tokenManager: TokenManager
    private lateinit var repository: AuthRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        binding = ActivityLoginBinding.inflate(layoutInflater)
        setContentView(binding.root)

        tokenManager = TokenManager(this)
        repository = AuthRepository(ApiClient.retrofit.create(ApiService::class.java), tokenManager)

        if (tokenManager.isLoggedIn()) {
            allerVersAccueil(depuisLogin = false)
            return
        }

        binding.btnLogin.setOnClickListener {
            val email = binding.etEmail.text.toString().trim()
            val password = binding.etPassword.text.toString().trim()
            if (email.isEmpty() || password.isEmpty()) {
                afficherErreur(getString(R.string.error_champs))
                return@setOnClickListener
            }
            cacherErreur()
            chargement(true)
            lifecycleScope.launch {
                when (val r = repository.login(email, password)) {
                    is AuthResult.Success -> allerVersAccueil(depuisLogin = true)
                    is AuthResult.Error -> {
                        chargement(false)
                        afficherErreur(r.message)
                    }
                }
            }
        }
    }

    private fun chargement(actif: Boolean) {
        binding.progressLogin.visibility = if (actif) View.VISIBLE else View.GONE
        binding.btnLogin.isEnabled = !actif
    }

    private fun afficherErreur(message: String) {
        binding.tvError.text = message
        binding.tvError.visibility = View.VISIBLE
    }

    private fun cacherErreur() { binding.tvError.visibility = View.GONE }

    private fun allerVersAccueil(depuisLogin: Boolean) {
        startActivity(Intent(this, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_DEPUIS_LOGIN, depuisLogin))
        finish()
    }
}

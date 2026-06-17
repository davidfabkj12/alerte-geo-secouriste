package com.lushi.secouriste.data.repository

import com.google.gson.Gson
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.AuthResponse
import com.lushi.secouriste.data.model.LoginRequest
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.util.messageReseau
import retrofit2.Response

class AuthRepository(
    private val apiService: ApiService,
    private val tokenManager: TokenManager
) {

    suspend fun login(email: String, password: String): AuthResult<Unit> {
        return try {
            val response = apiService.login(LoginRequest(email, password))
            if (response.isSuccessful && response.body()?.success == true) {
                val data = response.body()!!.data!!
                if (data.user.role != "secouriste") {
                    return AuthResult.Error("Ce compte n'est pas un compte secouriste.")
                }
                tokenManager.saveToken(data.token)
                tokenManager.saveUserId(data.user.id)
                tokenManager.saveUserRole(data.user.role)
                tokenManager.saveUserName(data.user.nom, data.user.prenom)
                tokenManager.saveContact(data.user.email, data.user.telephone)
                AuthResult.Success(Unit)
            } else {
                AuthResult.Error(messageErreur(response, "Identifiants incorrects"))
            }
        } catch (e: Exception) {
            AuthResult.Error(messageReseau(e))
        }
    }

    /** Lit le message serveur, y compris sur statut d'erreur (errorBody pour 4xx/5xx). */
    private fun messageErreur(response: Response<AuthResponse>, fallback: String): String {
        response.body()?.message?.let { if (it.isNotBlank()) return it }
        response.errorBody()?.string()?.let { raw ->
            if (raw.isNotBlank()) {
                try {
                    Gson().fromJson(raw, AuthResponse::class.java)?.message
                        ?.let { if (it.isNotBlank()) return it }
                } catch (_: Exception) { /* corps non-JSON */ }
            }
        }
        return fallback
    }
}

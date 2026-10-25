package com.lushi.secouriste.data.repository

import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.AuthResponse
import com.lushi.secouriste.data.model.LoginRequest
import com.lushi.secouriste.data.model.MqttIdentifiants
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.util.messageReseau
import com.lushi.secouriste.util.messageServeur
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
                data.mqtt?.let { tokenManager.saveMqttIdentifiants(it) }
                AuthResult.Success(Unit)
            } else {
                AuthResult.Error(messageErreur(response, "Identifiants incorrects"))
            }
        } catch (e: Exception) {
            AuthResult.Error(messageReseau(e))
        }
    }

    /**
     * Identifiants MQTT personnels : ceux reçus au login, sinon demandés au backend
     * (session ouverte avant leur mise en place) puis mémorisés. null si le backend
     * n'en fournit pas (broker à compte partagé) ou s'il est injoignable.
     */
    suspend fun identifiantsMqtt(): MqttIdentifiants? {
        tokenManager.getMqttIdentifiants()?.let { return it }
        val token = tokenManager.getToken() ?: return null
        return try {
            val r = apiService.identifiantsMqtt("Bearer $token")
            r.body()?.data?.takeIf { r.isSuccessful }?.also { tokenManager.saveMqttIdentifiants(it) }
        } catch (e: Exception) {
            null
        }
    }

    private fun messageErreur(response: Response<AuthResponse>, fallback: String): String =
        messageServeur(response, fallback)
}

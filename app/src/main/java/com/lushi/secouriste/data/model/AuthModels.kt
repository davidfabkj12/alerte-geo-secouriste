package com.lushi.secouriste.data.model

/** Enveloppe commune des réponses du backend : `{ success, message?, data? }`. */
interface ReponseApi {
    val success: Boolean
    val message: String?
}

data class LoginRequest(
    val email: String,
    val password: String
)

data class AuthResponse(
    override val success: Boolean,
    override val message: String?,
    val data: AuthData?
) : ReponseApi

data class AuthData(
    val token: String,
    val user: UserData,
    // Identifiants personnels du broker MQTT (absents si le backend utilise un
    // broker à compte partagé).
    val mqtt: MqttIdentifiants? = null
)

/** Compte MQTT du secouriste : il ne peut lire que ses propres topics. */
data class MqttIdentifiants(
    val username: String,
    val password: String
)

data class MqttIdentifiantsResponse(
    override val success: Boolean,
    override val message: String?,
    val data: MqttIdentifiants?
) : ReponseApi

data class UserData(
    val id: String,
    val nom: String,
    val prenom: String,
    val email: String,
    val telephone: String,
    val role: String
)

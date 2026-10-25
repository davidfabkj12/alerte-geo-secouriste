package com.lushi.secouriste.data.network

import com.lushi.secouriste.data.model.AlerteDetailResponse
import com.lushi.secouriste.data.model.AuthResponse
import com.lushi.secouriste.data.model.DisponibiliteRequest
import com.lushi.secouriste.data.model.InterventionsResponse
import com.lushi.secouriste.data.model.LoginRequest
import com.lushi.secouriste.data.model.MqttIdentifiantsResponse
import com.lushi.secouriste.data.model.PositionRequest
import com.lushi.secouriste.data.model.ProfilResponse
import com.lushi.secouriste.data.model.PropositionsResponse
import com.lushi.secouriste.data.model.RepondreRequest
import com.lushi.secouriste.data.model.SimpleResponse
import com.lushi.secouriste.data.model.StatutRequest
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PATCH
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Streaming

interface ApiService {

    @POST("auth/login")
    suspend fun login(@Body request: LoginRequest): Response<AuthResponse>

    /** Identifiants MQTT personnels (session ouverte avant leur mise en place). */
    @GET("auth/mqtt")
    suspend fun identifiantsMqtt(
        @Header("Authorization") token: String
    ): Response<MqttIdentifiantsResponse>

    @GET("secouristes/mes-alertes")
    suspend fun mesInterventions(
        @Header("Authorization") token: String
    ): Response<InterventionsResponse>

    @GET("alertes/{id}")
    suspend fun getAlerte(
        @Header("Authorization") token: String,
        @Path("id") id: String
    ): Response<AlerteDetailResponse>

    @PATCH("alertes/{id}/statut")
    suspend fun majStatut(
        @Header("Authorization") token: String,
        @Path("id") id: String,
        @Body request: StatutRequest
    ): Response<SimpleResponse>

    /** Répond à une alerte proposée (avant qu'elle ne soit assignée) : accepter ou décliner. */
    @PATCH("alertes/{id}/repondre")
    suspend fun repondre(
        @Header("Authorization") token: String,
        @Path("id") id: String,
        @Body request: RepondreRequest
    ): Response<SimpleResponse>

    /** Propositions en attente de réponse (récupération après un redémarrage / notif manquée). */
    @GET("secouristes/mes-propositions")
    suspend fun mesPropositions(
        @Header("Authorization") token: String
    ): Response<PropositionsResponse>

    @PATCH("secouristes/position")
    suspend fun majPosition(
        @Header("Authorization") token: String,
        @Body request: PositionRequest
    ): Response<SimpleResponse>

    @PATCH("secouristes/statut")
    suspend fun majDisponibilite(
        @Header("Authorization") token: String,
        @Body request: DisponibiliteRequest
    ): Response<SimpleResponse>

    @GET("secouristes/moi")
    suspend fun monProfil(
        @Header("Authorization") token: String
    ): Response<ProfilResponse>

    @GET("secouristes/mon-historique")
    suspend fun monHistorique(
        @Header("Authorization") token: String
    ): Response<InterventionsResponse>

    @Multipart
    @POST("alertes/{id}/rapport")
    suspend fun envoyerRapport(
        @Header("Authorization") token: String,
        @Path("id") id: String,
        @Part("texte") texte: RequestBody,
        @Part fichier: MultipartBody.Part?
    ): Response<SimpleResponse>

    @Streaming
    @GET("alertes/{id}/rapport/fichier")
    suspend fun telechargerRapport(
        @Header("Authorization") token: String,
        @Path("id") id: String
    ): Response<ResponseBody>
}

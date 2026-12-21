package com.lushi.secouriste.data.network

import com.lushi.secouriste.BuildConfig
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {

    // URL du backend et du broker (build.gradle.kts / local.properties) : en dev,
    // http://IP:port/api/ et tcp://IP:1883 ; en release, https://DOMAINE/api/ et
    // wss://DOMAINE/mqtt (MQTT sur WebSocket chiffré, derrière Caddy).
    private val BASE_URL = BuildConfig.API_BASE_URL

    /** URL du broker MQTT. */
    val BROKER_URL: String = BuildConfig.MQTT_URL

    /**
     * Identifiants MQTT partagés (broker en ligne à compte unique). Vides avec le
     * broker du projet : chaque secouriste y a ses identifiants, reçus au login.
     */
    val MQTT_USER: String = BuildConfig.MQTT_USER
    val MQTT_PASS: String = BuildConfig.MQTT_PASS

    // Corps des requêtes journalisés en debug uniquement : ils contiennent le mot
    // de passe au login et le JWT de chaque appel. Rien en release.
    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY
                else HttpLoggingInterceptor.Level.NONE
    }

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(loggingInterceptor)
        .addInterceptor(SessionExpiryInterceptor())
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    // Le serveur peut avoir enregistré la transition avant la perte de la réponse.
    private val clientStatut = okHttpClient.newBuilder()
        // Éviter une connexion inactive déjà fermée par le serveur sans rejouer le PATCH.
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .retryOnConnectionFailure(false)
        .build()

    val retrofit: Retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .callFactory { request ->
            val chemin = request.url.pathSegments
            val transition = request.method == "PATCH" && chemin.size >= 3 &&
                chemin[chemin.size - 3] == "alertes" && chemin.last() == "statut"
            val client = if (transition) clientStatut else okHttpClient
            client.newCall(request)
        }
        .addConverterFactory(GsonConverterFactory.create())
        .build()
}

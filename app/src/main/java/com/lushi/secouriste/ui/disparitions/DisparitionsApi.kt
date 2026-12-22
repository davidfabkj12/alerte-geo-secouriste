package com.lushi.secouriste.ui.disparitions

import android.content.Context
import android.content.res.Resources
import androidx.annotation.StringRes
import com.lushi.secouriste.R
import com.google.gson.JsonObject
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.SessionExpiryInterceptor
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Path
import java.io.IOException

data class EvenementDisparition(val id: String, val retrait: Boolean) {
    companion object {
        private val uuid = Regex("[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")

        fun lire(objet: JsonObject): EvenementDisparition? {
            val id = objet.get("disparition_id")?.takeIf { it.isJsonPrimitive }?.asString ?: return null
            if (!uuid.matches(id)) return null
            val action = objet.get("evenement")?.takeIf { it.isJsonPrimitive }?.asString
            return when (action) {
                "nouvelle" -> EvenementDisparition(id, false)
                "retiree" -> EvenementDisparition(id, true)
                else -> null
            }
        }
    }
}

data class Reponse<T>(val data: T)
data class Fiche(
    val id: String, val ville: String, val prenom: String, val age: Int, val statut: String,
    val signalement: String, val dernier_lieu: String, val disparition_at: String,
    val numero_urgence: String?, val telephone_famille: String?, val telephone_organisation: String?
) {
    @get:StringRes val mention: Int get() = when (statut) {
        "non_verifiee" -> R.string.disparition_non_verifiee
        "validee" -> R.string.disparition_validee
        else -> R.string.disparition_indisponible
    }

    fun identite(res: Resources): String = res.getQuantityString(R.plurals.disparition_identite, age, prenom, age)

    /** Libellé (ressource) et numéro de chaque contact affichable selon l'état de la fiche. */
    fun contacts(): List<Pair<Int, String>> = when (statut) {
        "non_verifiee" -> listOfNotNull(numero_urgence?.let { R.string.disparition_contact_urgences to it })
        "validee" -> listOfNotNull(telephone_famille?.let { R.string.disparition_contact_famille to it },
            telephone_organisation?.let { R.string.disparition_contact_organisation to it })
        else -> emptyList()
    }
}

interface DisparitionsApi {
    @GET("disparitions") suspend fun liste(): Reponse<List<Fiche>>
    @GET("disparitions/{id}") suspend fun fiche(@Path("id") id: String): Reponse<Fiche>
    @GET("disparitions/{id}/photo") suspend fun photo(@Path("id") id: String): ResponseBody

    companion object {
        // Les portraits et numéros ne passent pas par le journal HTTP de debug.
        private val client = OkHttpClient.Builder().followRedirects(false)
            .addInterceptor(SessionExpiryInterceptor()).build()

        fun ouvrir(context: Context): DisparitionsApi {
            val session = TokenManager(context.applicationContext)
            val prive = client.newBuilder().addInterceptor { chaine ->
                val jeton = session.getToken() ?: throw IOException("Session absente")
                chaine.proceed(chaine.request().newBuilder().header("Authorization", "Bearer $jeton").build())
            }.build()
            return ApiClient.retrofit.newBuilder().client(prive).build().create(DisparitionsApi::class.java)
        }
    }
}

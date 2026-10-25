package com.lushi.secouriste.util

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.lushi.secouriste.data.model.ReponseApi
import retrofit2.Response

/**
 * Message renvoyé par le serveur (`{ success, message }`), y compris sur un statut
 * d'erreur : pour les 4xx/5xx, Retrofit place le corps dans errorBody() et non dans
 * body(). Sans ça, « Cette alerte ne vous est pas assignée » (403) ou « Cette alerte
 * n'est plus disponible » (409) étaient remplacés par un texte générique.
 * Repli sur [fallback] si rien d'exploitable.
 */
fun messageServeur(response: Response<out ReponseApi>, fallback: String): String {
    response.body()?.message?.let { if (it.isNotBlank()) return it }
    val brut = try { response.errorBody()?.string() } catch (_: Exception) { null }
    if (!brut.isNullOrBlank()) {
        try {
            val json = Gson().fromJson(brut, JsonObject::class.java)
            val message = json?.get("message")?.takeIf { !it.isJsonNull }?.asString
            if (!message.isNullOrBlank()) return message
        } catch (_: Exception) { /* corps non-JSON */ }
    }
    return fallback
}

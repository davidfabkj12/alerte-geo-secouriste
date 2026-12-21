package com.lushi.secouriste.data.network

import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException

class ConnexionStatutTest {
    private fun envoyer(serveur: MockWebServer, statut: Boolean) {
        val requete = if (statut) {
            Request.Builder().url(serveur.url("/api/alertes/essai/statut"))
                .patch("""{"statut":"cloture"}""".toRequestBody())
        } else {
            Request.Builder().url(serveur.url("/api/mes-alertes"))
        }
        ApiClient.retrofit.callFactory().newCall(requete.build()).execute().use {
            assertEquals(200, it.code)
            it.body?.string()
        }
    }

    @Test
    fun lesTransitionsNeReprennentPasDeConnexionInactive() {
        MockWebServer().use { serveur ->
            repeat(4) { serveur.enqueue(MockResponse().setBody("ok")) }
            envoyer(serveur, statut = false)
            envoyer(serveur, statut = true)
            envoyer(serveur, statut = true)
            envoyer(serveur, statut = false)

            // Numéro de la requête sur sa connexion HTTP, à partir de zéro.
            assertEquals(listOf(0, 0, 0, 1), List(4) { serveur.takeRequest().sequenceNumber })
        }
    }

    @Test
    fun uneReponsePerdueNeProvoquePasDeDeuxiemeEnvoi() {
        MockWebServer().use { serveur ->
            serveur.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            serveur.enqueue(MockResponse().setBody("ok"))
            assertThrows(IOException::class.java) { envoyer(serveur, statut = true) }
            assertEquals(1, serveur.requestCount)
        }
    }
}

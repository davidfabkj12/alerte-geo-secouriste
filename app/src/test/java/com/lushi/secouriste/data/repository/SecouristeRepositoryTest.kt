package com.lushi.secouriste.data.repository

import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.InterventionsResponse
import com.lushi.secouriste.data.model.SimpleResponse
import com.lushi.secouriste.data.network.ApiService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response
import java.net.SocketTimeoutException

class SecouristeRepositoryTest {

    private lateinit var api: ApiService
    private lateinit var tokenManager: TokenManager
    private lateinit var repo: SecouristeRepository

    @Before
    fun setup() {
        api = mockk()
        tokenManager = mockk(relaxed = true)
        every { tokenManager.getToken() } returns "jeton"
        repo = SecouristeRepository(api, tokenManager)
    }

    private fun erreur(code: Int, json: String) =
        Response.error<SimpleResponse>(code, json.toResponseBody("application/json".toMediaTypeOrNull()))

    @Test
    fun `statut refuse (403) - le message du serveur remonte, pas un texte generique`() = runTest {
        coEvery { api.majStatut(any(), any(), any()) } returns
            erreur(403, """{"success":false,"message":"Cette alerte ne vous est pas assignée"}""")

        val r = repo.majStatut("a1", "en_route")

        assertEquals("Cette alerte ne vous est pas assignée", (r as AuthResult.Error).message)
    }

    @Test
    fun `acceptation trop tardive (409) - message du serveur`() = runTest {
        coEvery { api.repondre(any(), any(), any()) } returns
            erreur(409, """{"success":false,"message":"Cette alerte n'est plus disponible"}""")

        val r = repo.repondre("a1", "accepter")

        assertEquals("Cette alerte n'est plus disponible", (r as AuthResult.Error).message)
    }

    @Test
    fun `corps d'erreur non JSON - repli sur le message par defaut`() = runTest {
        coEvery { api.majStatut(any(), any(), any()) } returns
            Response.error(502, "<html>Bad Gateway</html>".toResponseBody("text/html".toMediaTypeOrNull()))

        val r = repo.majStatut("a1", "en_route")

        assertEquals("Mise à jour impossible", (r as AuthResult.Error).message)
    }

    @Test
    fun `succes - liste des interventions`() = runTest {
        coEvery { api.mesInterventions("Bearer jeton") } returns
            Response.success(InterventionsResponse(true, null, emptyList()))

        val r = repo.mesInterventions()

        assertTrue(r is AuthResult.Success && r.data.isEmpty())
    }

    @Test
    fun `sans token - session expiree, aucun appel reseau`() = runTest {
        every { tokenManager.getToken() } returns null

        val r = repo.majPosition(-11.66, 27.48)

        assertEquals("Session expirée, reconnectez-vous", (r as AuthResult.Error).message)
        coVerify(exactly = 0) { api.majPosition(any(), any()) }
    }

    @Test
    fun `delai depasse - message reseau comprehensible`() = runTest {
        coEvery { api.majDisponibilite(any(), any()) } throws SocketTimeoutException()

        val r = repo.majDisponibilite("en_service")

        assertEquals("Le serveur met trop de temps à répondre. Réessayez.", (r as AuthResult.Error).message)
    }

    @Test
    fun `cloture sans reponse - verifier avant de reessayer`() = runTest {
        coEvery { api.majStatut(any(), any(), any()) } throws SocketTimeoutException()
        val erreur = repo.majStatut("id", "cloture") as AuthResult.Error
        assertEquals("Problème réseau. Clôture non confirmée. Vérifiez le statut avant de réessayer.", erreur.message)
    }

    @Test
    fun `rapport sans reponse - distinguer le rapport de la cloture`() = runTest {
        coEvery { api.envoyerRapport(any(), any(), any(), null) } throws java.io.IOException()
        val erreur = repo.envoyerRapport("id", "Test", null) as AuthResult.Error
        assertEquals("Envoi du rapport non confirmé. Vérifiez votre connexion et réessayez l’envoi.", erreur.message)
    }

    @Test
    fun `cloture refusee - conserver la raison du serveur`() = runTest {
        coEvery { api.majStatut(any(), any(), any()) } returns
            erreur(409, """{"success":false,"message":"Intervention déjà clôturée"}""")
        val erreur = repo.majStatut("id", "cloture") as AuthResult.Error
        assertEquals("Intervention déjà clôturée", erreur.message)
    }
}

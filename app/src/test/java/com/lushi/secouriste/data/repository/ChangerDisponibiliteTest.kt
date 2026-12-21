package com.lushi.secouriste.data.repository

import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.SimpleResponse
import com.lushi.secouriste.data.network.ApiService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.net.ConnectException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import retrofit2.Response

class ChangerDisponibiliteTest {
    private val api = mockk<ApiService>()
    private val jeton = mockk<TokenManager>(relaxed = true) { every { getToken() } returns "jeton" }
    private val repo = SecouristeRepository(api, jeton)

    @Test
    fun `demande acceptee - etat demande, sans relecture`() = runTest {
        coEvery { api.majDisponibilite(any(), any()) } returns
            Response.success(mockk<SimpleResponse> { every { success } returns true })

        assertEquals(Disponibilite(false), repo.changerDisponibilite(demandee = false, actuelle = true))
        coVerify(exactly = 0) { api.monProfil(any()) }
    }

    @Test
    fun `serveur injoignable - on revient a l'etat precedent avec un message`() = runTest {
        coEvery { api.majDisponibilite(any(), any()) } throws ConnectException()
        coEvery { api.monProfil(any()) } throws ConnectException()

        for (actuelle in listOf(true, false)) {
            val r = repo.changerDisponibilite(demandee = !actuelle, actuelle = actuelle)
            assertEquals(actuelle, r.enService)
            assertNotNull(r.erreur)
        }
    }

    @Test
    fun `echec puis relecture - l'etat du serveur l'emporte`() = runTest {
        coEvery { api.majDisponibilite(any(), any()) } throws ConnectException()
        for ((statut, attendu) in listOf("hors_service" to false, "en_service" to true, "en_intervention" to true)) {
            profil(statut)
            val r = repo.changerDisponibilite(demandee = !attendu, actuelle = !attendu)
            assertEquals(statut, attendu, r.enService)
            assertNotNull(statut, r.erreur)
        }
    }

    @Test
    fun `reponse perdue mais demande enregistree - pas d'erreur`() = runTest {
        coEvery { api.majDisponibilite(any(), any()) } throws ConnectException()
        profil("en_service")

        assertEquals(Disponibilite(true), repo.changerDisponibilite(demandee = true, actuelle = false))
    }

    @Test
    fun `relecture sans fin - bornee, etat precedent`() = runTest {
        coEvery { api.majDisponibilite(any(), any()) } throws ConnectException()
        coEvery { api.monProfil(any()) } coAnswers { awaitCancellation() }

        val r = repo.changerDisponibilite(demandee = true, actuelle = false)
        assertEquals(false, r.enService)
        assertNotNull(r.erreur)
    }

    private fun profil(statutServeur: String) {
        coEvery { api.monProfil(any()) } returns Response.success(mockk {
            every { success } returns true
            every { data } returns mockk { every { statut } returns statutServeur }
        })
    }
}

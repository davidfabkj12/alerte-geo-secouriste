package com.lushi.secouriste.util

import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConfirmationArretSuiviTest {
    private val repo = mockk<SecouristeRepository>()

    @Test
    fun `intervention en cours - confirmation demandee`() = runTest {
        coEvery { repo.mesInterventions() } returns AuthResult.Success(listOf(mockk<Intervention>()))
        assertEquals(ConfirmationArretSuivi.INTERVENTION_EN_COURS, repo.confirmationArretSuivi())
    }

    @Test
    fun `aucune intervention - pas de confirmation`() = runTest {
        coEvery { repo.mesInterventions() } returns AuthResult.Success(emptyList())
        assertNull(repo.confirmationArretSuivi())
    }

    @Test
    fun `serveur injoignable - confirmation demandee`() = runTest {
        coEvery { repo.mesInterventions() } returns AuthResult.Error("Serveur injoignable")
        assertEquals(ConfirmationArretSuivi.ETAT_INCONNU, repo.confirmationArretSuivi())
    }

    @Test
    fun `serveur trop lent - confirmation demandee apres trois secondes`() = runTest {
        coEvery { repo.mesInterventions() } coAnswers {
            delay(30_000)
            AuthResult.Success(emptyList())
        }
        assertEquals(ConfirmationArretSuivi.ETAT_INCONNU, repo.confirmationArretSuivi())
        assertEquals(3_000L, testScheduler.currentTime)
    }
}

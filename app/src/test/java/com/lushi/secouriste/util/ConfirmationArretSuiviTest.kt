package com.lushi.secouriste.util

import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

    @Test
    fun `reponse rapide - aucun signal tardif`() = runTest {
        coEvery { repo.mesInterventions() } coAnswers {
            delay(100)
            AuthResult.Success(emptyList())
        }
        assertNull(repo.confirmationArretSuivi { error("Signal inattendu") })
        assertEquals(100L, testScheduler.currentTime)
    }

    @Test
    fun `verification lente - un seul signal avant la confirmation`() = runTest {
        coEvery { repo.mesInterventions() } coAnswers {
            delay(30_000)
            AuthResult.Success(emptyList())
        }
        val signaux = mutableListOf<Long>()
        val resultat = repo.confirmationArretSuivi { signaux.add(testScheduler.currentTime) }
        assertEquals(listOf(500L), signaux)
        assertEquals(ConfirmationArretSuivi.ETAT_INCONNU, resultat)
        assertEquals(3_000L, testScheduler.currentTime)
    }

    @Test
    fun `verification abandonnee - aucun signal apres avoir quitte le profil`() = runTest {
        coEvery { repo.mesInterventions() } coAnswers {
            delay(2_000)
            AuthResult.Success(emptyList())
        }
        val verification = launch { repo.confirmationArretSuivi { error("Signal tardif") } }
        delay(200)
        verification.cancel()
        verification.join()
        assertEquals(200L, testScheduler.currentTime)
    }
}

package com.lushi.secouriste.util

import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.Disponibilite
import com.lushi.secouriste.data.repository.SecouristeRepository
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DisponibiliteStateTest {
    private val repo = mockk<SecouristeRepository>()
    private val envois = mutableListOf<String>()
    private var echecsAnnonces = 0

    @Before
    fun preparer() {
        ArchTaskExecutor.getInstance().setDelegate(object : TaskExecutor() {
            override fun executeOnDiskIO(tache: Runnable) = tache.run()
            override fun postToMainThread(tache: Runnable) = tache.run()
            override fun isMainThread() = true
        })
        DisponibiliteState.reinitialiser()
        DisponibiliteState.definir(true)
    }

    @After
    fun nettoyer() {
        DisponibiliteState.reinitialiser()
        ArchTaskExecutor.getInstance().setDelegate(null)
    }

    private fun horsService(vararg reponses: AuthResult<Unit>) {
        val suite = reponses.toMutableList()
        coEvery { repo.majDisponibilite("hors_service") } answers {
            envois += "hors_service"
            if (suite.size > 1) suite.removeAt(0) else suite.first()
        }
    }

    @Test
    fun `serveur injoignable - renvoi jusqu'a l'enregistrement, un seul message`() = runTest {
        val echec = AuthResult.Error("Serveur injoignable")
        horsService(echec, echec, AuthResult.Success(Unit))

        DisponibiliteState.imposerHorsService()
        assertEquals(false, DisponibiliteState.enService.value)
        DisponibiliteState.confirmerHorsService(repo) { echecsAnnonces++ }

        assertEquals(3, envois.size)
        assertEquals(1, echecsAnnonces)
        assertFalse(DisponibiliteState.horsServiceAConfirmer)
        assertEquals(15_000L, testScheduler.currentTime)
    }

    @Test
    fun `refus pendant la mise en service - la reponse tardive ne remet pas en service`() = runTest {
        val reponse = CompletableDeferred<Unit>()
        coEvery { repo.changerDisponibilite(true, any()) } coAnswers {
            envois += "en_service"
            reponse.await()
            Disponibilite(true)
        }
        horsService(AuthResult.Success(Unit))
        var erreur: String? = "non renvoyée"
        launch { erreur = DisponibiliteState.demander(repo, actif = true, actuelle = false) }
        runCurrent()

        DisponibiliteState.imposerHorsService()
        launch { DisponibiliteState.confirmerHorsService(repo) { echecsAnnonces++ } }
        runCurrent()
        assertEquals(listOf("en_service"), envois)
        reponse.complete(Unit)
        runCurrent()

        assertEquals(listOf("en_service", "hors_service"), envois)
        assertEquals(false, DisponibiliteState.enService.value)
        assertNull(erreur)
        assertFalse(DisponibiliteState.horsServiceAConfirmer)
    }

    @Test
    fun `remise en service acceptee - les renvois s'arretent`() = runTest {
        horsService(AuthResult.Error("Serveur injoignable"))
        coEvery { repo.changerDisponibilite(true, any()) } returns Disponibilite(true)
        DisponibiliteState.imposerHorsService()
        launch { DisponibiliteState.confirmerHorsService(repo) { echecsAnnonces++ } }
        runCurrent()

        DisponibiliteState.demander(repo, actif = true, actuelle = false)
        advanceTimeBy(300_000)

        assertEquals(1, envois.size)
        assertEquals(true, DisponibiliteState.enService.value)
    }

    @Test
    fun `remise en service en echec - les renvois continuent`() = runTest {
        horsService(AuthResult.Error("Serveur injoignable"), AuthResult.Success(Unit))
        coEvery { repo.changerDisponibilite(true, any()) } returns Disponibilite(false, "Serveur injoignable")
        DisponibiliteState.imposerHorsService()
        launch { DisponibiliteState.confirmerHorsService(repo) { echecsAnnonces++ } }
        runCurrent()

        DisponibiliteState.demander(repo, actif = true, actuelle = false)
        assertTrue(DisponibiliteState.horsServiceAConfirmer)
        advanceTimeBy(6_000)

        assertEquals(2, envois.size)
        assertFalse(DisponibiliteState.horsServiceAConfirmer)
    }

    @Test
    fun `deconnexion - les renvois s'arretent`() = runTest {
        horsService(AuthResult.Error("Serveur injoignable"))
        DisponibiliteState.imposerHorsService()
        launch { DisponibiliteState.confirmerHorsService(repo) { echecsAnnonces++ } }
        runCurrent()

        DisponibiliteState.reinitialiser()
        advanceTimeBy(300_000)

        assertEquals(1, envois.size)
        assertFalse(DisponibiliteState.initialise)
    }
}

package com.lushi.secouriste

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.network.SessionManager
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Session expirée ou compte suspendu pendant que l'application est en arrière-plan : le
 * service de suivi doit s'arrêter de lui-même (GPS, temps réel, « Vous êtes en service »),
 * sans attendre que l'écran principal soit rouvert.
 */
@RunWith(AndroidJUnit4::class)
class FinDeSessionTest {

    private val instr = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instr.targetContext
    private val tokens = TokenManager(context)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    @Before
    fun preparer() {
        for (p in listOf("ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS")) {
            instr.uiAutomation.grantRuntimePermission(context.packageName, "android.permission.$p")
        }
        tokens.clear()
        instr.runOnMainSync { SessionManager.consommer() }
    }

    @After
    fun nettoyer() {
        InterventionService.arreter(context)
        attendre { !serviceActif() }
        instr.runOnMainSync { SessionManager.consommer() }
        effacerJetonDurablement()
        notifications.cancelAll()
    }

    @Test
    fun leServiceSArreteQuandLaSessionExpire() {
        demarrerService()
        SessionManager.signalerExpiration()
        assertTrue("service arrêté après la fin de session", attendre { !serviceActif() })
    }

    @Test
    fun unAvisRemplaceLeServiceSiLaSessionEstEncoreOuverte() {
        tokens.saveToken("jeton-essai")
        demarrerService()
        SessionManager.signalerExpiration()
        assertTrue(attendre { !serviceActif() })
        assertTrue("avis de fin de session affiché", attendre { avisAffiche() })
    }

    @Test
    fun pasDAvisSiLEcranADejaFermeLaSession() {
        demarrerService() // aucun jeton : l'écran a déjà fermé la session
        SessionManager.signalerExpiration()
        assertTrue(attendre { !serviceActif() })
        Thread.sleep(500)
        assertFalse("pas d'avis en double avec l'écran de connexion", avisAffiche())
    }

    @Test
    fun unServiceDemarreApresLExpirationSArreteAussitot() {
        instr.runOnMainSync { SessionManager.signalerExpiration() }
        assertTrue(InterventionService.demarrer(context))
        Thread.sleep(1500)
        assertTrue("service arrêté dès son démarrage", attendre { !serviceActif() })
    }

    /**
     * clear() écrit en différé (apply) : le processus de test peut se terminer avant, et le faux
     * jeton survivait alors, si bien que LoginActivity ouvrait l'accueil dans le test suivant.
     * commit() sur le même fichier (instance partagée par le processus) attend cette écriture.
     */
    private fun effacerJetonDurablement() {
        tokens.clear()
        context.getSharedPreferences("secouriste_prefs", Context.MODE_PRIVATE).edit().commit()
    }

    private fun demarrerService() {
        assertTrue(InterventionService.demarrer(context))
        assertTrue("service démarré", attendre { serviceActif() })
    }

    @Suppress("DEPRECATION") // renvoie encore les services de l'application appelante
    private fun serviceActif(): Boolean =
        context.getSystemService(ActivityManager::class.java).getRunningServices(Int.MAX_VALUE)
            .any { it.service.className == InterventionService::class.java.name }

    private fun avisAffiche(): Boolean =
        notifications.activeNotifications.any { it.id == InterventionService.NOTIF_FIN_SESSION_ID }

    private fun attendre(condition: () -> Boolean): Boolean {
        repeat(50) { if (condition()) return true; Thread.sleep(100) }
        return condition()
    }
}

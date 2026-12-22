package com.lushi.secouriste

import android.app.Notification
import android.app.NotificationManager
import android.os.Build
import android.service.notification.StatusBarNotification
import androidx.test.platform.app.InstrumentationRegistry
import com.lushi.secouriste.ui.disparitions.Fiche
import com.lushi.secouriste.ui.disparitions.SuiviDisparitions
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/**
 * Sans groupe propre à l'application, Android réunit d'office ses notifications : toucher ce groupe
 * ouvrait l'accueil au lieu de l'onglet Disparitions et effaçait les fiches.
 */
class GroupeDisparitionsTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private val manager = ctx.getSystemService(NotificationManager::class.java)
    private val ids = (1..3).map { "00000000-0000-4000-8000-00000000009$it" }

    private fun fiche(id: String) = Fiche(id, "Ville test", "Noa", 9, "non_verifiee", "Veste", "Parc",
        "2026-01-01T12:00:00.000Z", "000", null, null)

    private fun fiches() = manager.activeNotifications.filter { it.id == SuiviDisparitions.NUMERO }
    private fun resume(): StatusBarNotification? = manager.activeNotifications.singleOrNull { it.id == SuiviDisparitions.RESUME }

    @Before fun autoriser() {
        if (Build.VERSION.SDK_INT >= 33) {
            instr.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.POST_NOTIFICATIONS")
        }
        SuiviDisparitions.reconcilier(ctx, emptySet())
    }

    @After fun nettoyer() = SuiviDisparitions.reconcilier(ctx, emptySet())

    @Test fun lesFichesFormentUnGroupeQuiOuvreLesDisparitions() {
        ids.forEach { SuiviDisparitions.notifier(ctx, fiche(it)) }
        attendre { fiches().size == 3 && resume() != null }
        val resume = resume()!!.notification
        assertTrue(resume.flags and Notification.FLAG_GROUP_SUMMARY != 0)
        assertEquals(SuiviDisparitions.GROUPE, resume.group)
        fiches().forEach {
            assertEquals(SuiviDisparitions.GROUPE, it.notification.group)
            // Même demande que chaque fiche : le résumé ouvre aussi l'onglet Disparitions.
            assertEquals(it.notification.contentIntent, resume.contentIntent)
        }

        SuiviDisparitions.retirer(ctx, ids[0])
        attendre { fiches().size == 2 }
        assertNotNull(resume())

        SuiviDisparitions.reconcilier(ctx, setOf(ids[1]))
        attendre { fiches().map { it.tag } == listOf(ids[1]) }
        assertNotNull(resume())

        SuiviDisparitions.retirer(ctx, ids[1])
        attendre { fiches().isEmpty() && resume() == null }
    }

    private fun attendre(condition: () -> Boolean) {
        repeat(50) {
            if (condition()) return
            Thread.sleep(100)
        }
        fail("État attendu absent")
    }
}

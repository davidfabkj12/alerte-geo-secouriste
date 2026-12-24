package com.lushi.secouriste

import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.ui.InterventionAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ProchainStatutTest {
    @Test
    fun leBoutonNeSeConfondPasAvecLeStatutAtteint() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val contexte = ContextThemeWrapper(
                instrumentation.targetContext, instrumentation.targetContext.applicationInfo.theme
            )
            val adapter = InterventionAdapter({}, { _, _ -> }, {}, {})
            // Même vue réutilisée : le libellé d'un statut ne doit pas rester sur le suivant.
            val ligne = adapter.onCreateViewHolder(FrameLayout(contexte), 0)
            for ((statut, texte) in listOf(
                "en_cours" to "Me déclarer en route",
                "en_route" to "Me déclarer sur place",
                "sur_place" to "Clôturer l'intervention",
                "en_attente" to "Démarrer"
            )) {
                adapter.soumettre(listOf(intervention(statut)))
                adapter.onBindViewHolder(ligne, 0)
                assertEquals(texte, ligne.b.btnAvancer.text.toString())
                assertNotEquals(ligne.b.tvStatut.text.toString(), ligne.b.btnAvancer.text.toString())
            }
        }
    }

    private fun intervention(statut: String): Intervention = Gson().fromJson(
        """{"id":"1","type_incident":"medical","statut":"$statut","latitude":0,"longitude":0}""",
        Intervention::class.java
    )
}

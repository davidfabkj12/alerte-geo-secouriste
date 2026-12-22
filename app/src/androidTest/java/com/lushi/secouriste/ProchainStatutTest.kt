package com.lushi.secouriste

import android.view.ContextThemeWrapper
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.ui.InterventionAdapter
import org.junit.Assert.assertEquals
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
            // Même vue réutilisée : la description d'un statut ne doit pas rester sur le suivant.
            val ligne = adapter.onCreateViewHolder(FrameLayout(contexte), 0)
            for ((statut, texte, description) in listOf(
                Triple("en_cours", "En route", "Statut suivant : En route"),
                Triple("en_route", "Sur place", "Statut suivant : Sur place"),
                Triple("en_attente", "Démarrer", null)
            )) {
                adapter.soumettre(listOf(intervention(statut)))
                adapter.onBindViewHolder(ligne, 0)
                assertEquals(texte, ligne.b.btnAvancer.text.toString())
                assertEquals(description, ligne.b.btnAvancer.contentDescription?.toString())
            }
        }
    }

    private fun intervention(statut: String): Intervention = Gson().fromJson(
        """{"id":"1","type_incident":"medical","statut":"$statut","latitude":0,"longitude":0}""",
        Intervention::class.java
    )
}

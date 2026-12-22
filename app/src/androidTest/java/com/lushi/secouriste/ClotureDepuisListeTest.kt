package com.lushi.secouriste

import android.view.ContextThemeWrapper
import android.view.View
import android.widget.FrameLayout
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.ui.InterventionAdapter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ClotureDepuisListeTest {
    @Test
    fun cloturerDepuisLaListeOuvreLeRapport() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val statuts = mutableListOf<String>()
        val rapports = mutableListOf<String>()
        instrumentation.runOnMainSync {
            val contexte = ContextThemeWrapper(
                instrumentation.targetContext, instrumentation.targetContext.applicationInfo.theme
            )
            val adapter = InterventionAdapter({}, { _, statut -> statuts += statut }, { rapports += it.id }, {})
            val ligne = adapter.onCreateViewHolder(FrameLayout(contexte), 0)
            adapter.soumettre(listOf(intervention("sur_place")))
            adapter.onBindViewHolder(ligne, 0)
            assertEquals(View.VISIBLE, ligne.b.btnCloturer.visibility)
            assertTrue(ligne.b.btnCloturer.performClick())
        }
        // Avant : la carte demandait directement le statut « cloture », sans proposer le rapport.
        assertEquals("aucune clôture directe", emptyList<String>(), statuts)
        assertEquals(listOf("1"), rapports)
    }

    private fun intervention(statut: String): Intervention = Gson().fromJson(
        """{"id":"1","type_incident":"medical","statut":"$statut","latitude":0,"longitude":0}""",
        Intervention::class.java
    )
}

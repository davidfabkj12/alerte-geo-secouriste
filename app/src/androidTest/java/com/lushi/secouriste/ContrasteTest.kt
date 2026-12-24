package com.lushi.secouriste

import android.content.res.Configuration
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.test.platform.app.InstrumentationRegistry
import com.lushi.secouriste.util.StatutUi
import org.junit.Assert.assertTrue
import org.junit.Test

/** Textes lisibles sur leur fond (WCAG AA, 4,5:1), de jour et de nuit. */
class ContrasteTest {

    @Test
    fun textesLisiblesDansLesDeuxThemes() {
        val contexte = InstrumentationRegistry.getInstrumentation().targetContext
        val statuts = listOf("en_attente", "en_cours", "en_route", "sur_place", "cloture", "annulee")
            .map { Triple(it, StatutUi.couleurStatut(it), StatutUi.couleurStatutFond(it)) }
        val textes = listOf(
            Triple("bouton principal", R.color.sur_primary, R.color.primary),
            Triple("bouton secondaire", R.color.primary, R.color.surface),
            Triple("itinéraire", R.color.primary, R.color.primary_light),
            Triple("texte secondaire", R.color.text_secondary, R.color.surface),
            Triple("texte secondaire sur le fond", R.color.text_secondary, R.color.background),
            Triple("avertissement", R.color.avertissement_texte, R.color.status_waiting_bg),
            Triple("erreur", R.color.status_active, R.color.surface),
            Triple("onglet actif", R.color.selection, R.color.surface)
        )
        for (nuit in listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES)) {
            val config = Configuration(contexte.resources.configuration)
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nuit
            val theme = contexte.createConfigurationContext(config)
            for ((nom, texte, fond) in statuts + textes) {
                val contraste = ColorUtils.calculateContrast(
                    ContextCompat.getColor(theme, texte), ContextCompat.getColor(theme, fond)
                )
                assertTrue("$nom, mode $nuit : contraste $contraste", contraste >= 4.5)
            }
        }
    }
}

package com.lushi.secouriste

import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test

class TitreInterventionsTest {
    @Test
    fun leTitreNeSeCoupeQuEntreDeuxMots() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val cible = instrumentation.targetContext
        instrumentation.runOnMainSync {
            // Petit téléphone (360 dp) en police agrandie, et écran étroit (320 dp) en police normale.
            for ((largeurDp, police) in listOf(360 to 1.35f, 320 to 1.0f)) {
                val config = Configuration(cible.resources.configuration).apply { fontScale = police }
                val contexte = ContextThemeWrapper(cible.createConfigurationContext(config), cible.applicationInfo.theme)
                for (indicateur in listOf(R.string.mqtt_connecte, R.string.mqtt_deconnecte)) {
                    val vue = LayoutInflater.from(contexte).inflate(R.layout.fragment_interventions, null)
                    vue.findViewById<TextView>(R.id.tv_mqtt).setText(indicateur)
                    val largeur = (largeurDp * contexte.resources.displayMetrics.density).toInt()
                    vue.measure(
                        View.MeasureSpec.makeMeasureSpec(largeur, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                    )
                    vue.layout(0, 0, vue.measuredWidth, vue.measuredHeight)
                    val titre = vue.findViewById<TextView>(R.id.tv_titre)
                    val lignes = titre.layout
                    for (ligne in 0 until lignes.lineCount - 1) {
                        val fin = lignes.getLineEnd(ligne)
                        assertTrue(
                            "Titre coupé dans un mot à $largeurDp dp, police $police : " +
                                "« ${titre.text.subSequence(lignes.getLineStart(ligne), fin)} »",
                            titre.text[fin - 1].isWhitespace()
                        )
                    }
                }
            }
        }
    }
}

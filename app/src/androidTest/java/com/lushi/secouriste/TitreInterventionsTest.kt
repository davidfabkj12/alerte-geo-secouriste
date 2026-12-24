package com.lushi.secouriste

import android.content.Context
import android.content.res.Configuration
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import com.google.gson.Gson
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.ui.InterventionAdapter
import org.junit.Assert.assertTrue
import org.junit.Test

/** Petit téléphone (360 dp) en police agrandie, et écran étroit (320 dp), agrandi ou non. */
class TitreInterventionsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun leTitreNeSeCoupeQuEntreDeuxMots() = surPetitsEcrans { contexte, ecran ->
        val vue = LayoutInflater.from(contexte).inflate(R.layout.fragment_interventions, null)
        vue.disposer(ecran.first)
        verifierMotsEntiers(vue.findViewById(R.id.tv_titre), ecran)
    }

    @Test
    fun leTypeEtLeStatutRestentEntiers() = surPetitsEcrans { contexte, ecran ->
        val adapter = InterventionAdapter({}, { _, _ -> }, {}, {})
        val ligne = adapter.onCreateViewHolder(FrameLayout(contexte), 0)
        for (type in listOf("medical", "securite", "incendie", "accident")) {
            adapter.soumettre(listOf(Gson().fromJson(
                """{"id":"1","type_incident":"$type","statut":"en_cours","latitude":0,"longitude":0}""",
                Intervention::class.java
            )))
            adapter.onBindViewHolder(ligne, 0)
            ligne.itemView.disposer(ecran.first - 32) // marges de l'accueil
            verifierMotsEntiers(ligne.b.tvType, ecran)
            verifierMotsEntiers(ligne.b.tvStatut, ecran)
        }
    }

    @Test
    fun lAlerteProposeePrecedeLeService() = surPetitsEcrans { contexte, ecran ->
        val vue = LayoutInflater.from(contexte).inflate(R.layout.fragment_interventions, null)
        val alerte = vue.findViewById<View>(R.id.card_nouvelle).apply { visibility = View.VISIBLE }
        vue.disposer(ecran.first)
        val service = vue.findViewById<View>(R.id.tv_service)
        val (hautAlerte, hautService) = listOf(alerte, service).map { v ->
            android.graphics.Rect().also { (vue as android.view.ViewGroup).offsetDescendantRectToMyCoords(v, it) }.top
        }
        assertTrue("alerte sous la carte de service", hautAlerte < hautService)
    }

    private fun surPetitsEcrans(controle: (Context, Pair<Int, Float>) -> Unit) {
        val cible = instrumentation.targetContext
        instrumentation.runOnMainSync {
            for (ecran in listOf(360 to 1.35f, 320 to 1.0f, 320 to 1.3f)) {
                val config = Configuration(cible.resources.configuration).apply { fontScale = ecran.second }
                controle(ContextThemeWrapper(cible.createConfigurationContext(config), cible.applicationInfo.theme), ecran)
            }
        }
    }

    private fun View.disposer(largeurDp: Int) {
        measure(
            View.MeasureSpec.makeMeasureSpec((largeurDp * resources.displayMetrics.density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        layout(0, 0, measuredWidth, measuredHeight)
    }

    private fun verifierMotsEntiers(vue: TextView, ecran: Pair<Int, Float>) {
        val lignes = vue.layout
        for (ligne in 0 until lignes.lineCount - 1) {
            val fin = lignes.getLineEnd(ligne)
            assertTrue(
                "Texte coupé dans un mot à ${ecran.first} dp, police ${ecran.second} : " +
                    "« ${vue.text.subSequence(lignes.getLineStart(ligne), fin)} »",
                vue.text[fin - 1].isWhitespace()
            )
        }
    }
}

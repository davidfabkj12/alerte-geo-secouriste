package com.lushi.secouriste.util

import org.junit.Test
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

class StatutUiTest {
    @Test
    fun repriseApresAcceptation() {
        check(StatutUi.libelleStatut("en_attente", false) == "En attente")
        check(StatutUi.prochainStatut("en_attente", false) == ("en_cours" to "Prendre en charge"))
        check(StatutUi.libelleStatut("en_attente", true) == "Attribuée")
        check(StatutUi.prochainStatut("en_attente", true) == ("en_cours" to "Démarrer"))
        check(StatutUi.prochainStatut("en_cours", true)?.first == "en_route")
        check(StatutUi.prochainStatut("annulee", true) == null)
    }

    @Test
    fun clotureMasqueeAvantChargement() {
        val fichier = File("src/main/res/layout/activity_detail_intervention.xml")
        val layout = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(fichier)
        val panneau = layout.getElementsByTagName("androidx.core.widget.NestedScrollView").item(0) as Element
        check(panneau.getAttribute("android:visibility") == "gone") {
            "Actions visibles avant réception du statut"
        }
    }

    @Test
    fun clotureReserveeAuxInterventionsDemarrees() {
        for (statut in listOf("en_attente", "annulee", "cloture", "inconnu")) {
            check(!StatutUi.enIntervention(statut)) { statut }
        }
        for (statut in listOf("en_cours", "en_route", "sur_place")) {
            check(StatutUi.enIntervention(statut)) { statut }
        }
    }
}

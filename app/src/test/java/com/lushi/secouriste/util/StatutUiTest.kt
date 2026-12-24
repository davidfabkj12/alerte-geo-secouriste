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
        // Sur place, plus de statut suivant : la clôture prend la place de l'action principale.
        check(StatutUi.prochainStatut("sur_place", true) == null && StatutUi.aCloturer("sur_place"))
        check(listOf("en_attente", "en_cours", "en_route", "cloture", "annulee").none(StatutUi::aCloturer))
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

    @Test
    fun confirmationsAccentuees() {
        check(StatutUi.confirmation("en_route").second == "Vous déclarer en route vers l'incident ?")
        check(StatutUi.confirmation("sur_place").second == "Vous déclarer arrivé sur place ?")
        check(
            StatutUi.confirmation("cloture") ==
                Triple("Clôturer", "Clôturer cette intervention ? Cette action est définitive.", "Clôturer")
        )
        check(StatutUi.confirmation("annulee").second == "Annuler cette intervention ? Cette action est définitive.")
    }

    @Test
    fun textesVisiblesSansAccentOublie() {
        // Formes sans accent déjà relevées dans l'application (liste non exhaustive).
        val oublis = Regex(
            "\\b(cloturer|definitive|declarer|arrive sur|temps reel|etes|coordonnees|itineraire|" +
                "trouvee|enregistre|installe|renseignee|passee|menees|etat de)\\b",
            RegexOption.IGNORE_CASE
        )
        // Textes affichés : contenu des <string> et chaînes entre guillemets du code.
        val chaines = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/strings.xml")).getElementsByTagName("string")
        val textes = (0 until chaines.length).map { "strings.xml" to chaines.item(it).textContent }
            .toMutableList()
        val litteral = Regex("\"(?:[^\"\\\\]|\\\\.)*\"")
        for (chemin in listOf(
            "src/main/java/com/lushi/secouriste/util/StatutUi.kt",
            "src/main/java/com/lushi/secouriste/DetailInterventionActivity.kt",
            "src/main/java/com/lushi/secouriste/util/NotificationHelper.kt"
        )) {
            litteral.findAll(File(chemin).readText()).forEach { textes += chemin to it.value }
        }
        for ((source, texte) in textes) {
            val oubli = oublis.find(texte)
            check(oubli == null) { "$source : « ${oubli?.value} » sans accent dans $texte" }
            // « a 300 m » pour « à 300 m » : préposition en tête d'un texte de distance.
            check(!texte.startsWith("\"a ") && !texte.startsWith("\" a ")) { "$source : « a » sans accent dans $texte" }
        }
    }

    @Test
    fun iconeDuTypeIgnoreeParLeLecteurDEcran() {
        // Le libellé du type (tv_type) est juste à côté : l'icône ne doit rien annoncer
        // d'autre, et surtout pas le nom de l'écran.
        for (nom in listOf("item_intervention", "item_historique", "activity_detail_intervention")) {
            val layout = DocumentBuilderFactory.newInstance().newDocumentBuilder()
                .parse(File("src/main/res/layout/$nom.xml"))
            val vues = layout.getElementsByTagName("ImageView")
            val icone = (0 until vues.length).map { vues.item(it) as Element }
                .single { it.getAttribute("android:id") == "@+id/iv_type" }
            check(icone.getAttribute("android:importantForAccessibility") == "no") { nom }
            check(icone.getAttribute("android:contentDescription") == "@null") { nom }
        }
    }
}

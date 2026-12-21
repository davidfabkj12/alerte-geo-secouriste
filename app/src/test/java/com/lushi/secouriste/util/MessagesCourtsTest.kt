package com.lushi.secouriste.util

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertTrue
import org.junit.Test

class MessagesCourtsTest {
    @Test
    fun `les messages courts tiennent sur deux lignes`() {
        // Android 12+ coupe un Toast après deux lignes, soit environ 80 caractères sur un téléphone.
        val noeuds = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/values/strings.xml")).getElementsByTagName("string")
        val textes = (0 until noeuds.length).associate {
            noeuds.item(it).attributes.getNamedItem("name").nodeValue to noeuds.item(it).textContent
        }
        for (nom in listOf(
            "alerte_declinee", "localisation_requise", "hors_service_non_enregistre", "session_expiree",
            "statut_enregistre", "intervention_cloturee", "cloture_avec_rapport", "maps_indisponible"
        )) {
            val texte = checkNotNull(textes[nom]) { "$nom absent" }.replace("\\'", "'")
            assertTrue("$nom : ${texte.length} caractères", texte.length <= 70)
        }
    }
}

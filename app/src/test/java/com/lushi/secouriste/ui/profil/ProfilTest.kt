package com.lushi.secouriste.ui.profil

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.w3c.dom.Element

class ProfilTest {
    @Test
    fun interrupteurDeDisponibiliteNomme() {
        // Le titre est un texte voisin : sans description, TalkBack ne lit que « OUI. Bouton ».
        val interrupteur = elements(
            "src/main/res/layout/fragment_interventions.xml",
            "com.google.android.material.materialswitch.MaterialSwitch"
        ).single { it.getAttribute("android:id") == "@+id/switch_dispo" }
        assertEquals("@string/disponible", interrupteur.getAttribute("android:contentDescription"))
    }

    @Test
    fun typeDOrganisationAccentue() {
        val textes = elements("src/main/res/values/strings.xml", "string")
            .associate { it.getAttribute("name") to it.textContent }
        assertEquals("Organisation étatique", textes["org_etatique"])
        assertEquals("Organisation privée", textes["org_privee"])
        val ecran = File("src/main/java/com/lushi/secouriste/ui/profil/ProfilFragment.kt").readText()
        assertFalse(Regex("Organisation (etatique|privee)").containsMatchIn(ecran))
    }

    private fun elements(fichier: String, balise: String): List<Element> {
        val noeuds = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(fichier)).getElementsByTagName(balise)
        return (0 until noeuds.length).map { noeuds.item(it) as Element }
    }
}

package com.lushi.secouriste.ui.disparitions

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.lushi.secouriste.R
import org.junit.Assert.*
import org.junit.Test

class DisparitionsTest {
    private val id = "00000000-0000-4000-8000-000000000001"
    private val fiche = Fiche(id, "Ville", "Test", 17, "non_verifiee", "Veste", "Parc", "", "000", "111", "222")
    private fun lire(json: String) = EvenementDisparition.lire(Gson().fromJson(json, JsonObject::class.java))

    @Test fun synchronisationEtRetrait() {
        assertEquals(EvenementDisparition(id, false), lire("""{"disparition_id":"$id","evenement":"nouvelle"}"""))
        assertEquals(EvenementDisparition(id, true), lire("""{"disparition_id":"$id","evenement":"retiree"}"""))
    }

    @Test fun aucuneConfusionAvecUnePropositionOuUnMessageInvalide() {
        assertNull(lire("""{"type":"nouvelle_alerte","alerte_id":"$id"}"""))
        assertNull(lire("""{"disparition_id":"$id","evenement":"inconnu"}"""))
        assertNull(lire("""{"disparition_id":null,"evenement":"nouvelle"}"""))
        assertNull(lire("""{"disparition_id":"incorrect","evenement":"retiree"}"""))
    }

    @Test fun mineurNonVerifieUrgencesUniquement() {
        assertEquals(listOf(R.string.disparition_contact_urgences to "000"), fiche.contacts())
        assertEquals(R.string.disparition_non_verifiee, fiche.mention)
        assertTrue(fiche.copy(statut = "retiree").contacts().isEmpty())
    }

    @Test fun validationAutoriseLesContactsConfirmes() {
        assertEquals(listOf(R.string.disparition_contact_famille to "111", R.string.disparition_contact_organisation to "222"),
            fiche.copy(statut = "validee").contacts())
        assertEquals(1, fiche.copy(statut = "validee", telephone_organisation = null).contacts().size)
    }
}

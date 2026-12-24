package com.lushi.secouriste.util

import com.lushi.secouriste.R

/** Libellés et couleurs des types d'incident et statuts d'alerte. */
object StatutUi {

    fun libelleType(type: String): String = when (type) {
        "medical"  -> "Médical"
        "securite" -> "Sécurité"
        "incendie" -> "Incendie"
        "accident" -> "Accident"
        "autre"    -> "Autre"
        else       -> type
    }

    fun libelleStatut(statut: String, attribuee: Boolean = false): String = when (statut) {
        "en_attente" -> if (attribuee) "Attribuée" else "En attente"
        "en_cours"   -> "Prise en charge"
        "en_route"   -> "En route"
        "sur_place"  -> "Sur place"
        "cloture"    -> "Clôturée"
        "annulee"    -> "Annulée"
        else         -> statut
    }

    fun couleurStatut(statut: String): Int = when (statut) {
        "en_attente" -> R.color.status_waiting
        "en_cours"   -> R.color.status_active
        "en_route"   -> R.color.status_enroute
        "sur_place"  -> R.color.status_onsite
        "cloture"    -> R.color.status_closed
        "annulee"    -> R.color.status_closed
        else         -> R.color.status_closed
    }

    /** Fond clair assorti pour une pastille de statut. */
    fun couleurStatutFond(statut: String): Int = when (statut) {
        "en_attente" -> R.color.status_waiting_bg
        "en_cours"   -> R.color.status_active_bg
        "en_route"   -> R.color.status_enroute_bg
        "sur_place"  -> R.color.status_onsite_bg
        "cloture"    -> R.color.status_closed_bg
        "annulee"    -> R.color.status_closed_bg
        else         -> R.color.status_closed_bg
    }

    /** Icone du type d'incident. */
    fun iconeType(type: String): Int = when (type) {
        "medical"  -> R.drawable.stethoscope
        "securite" -> R.drawable.shield
        "incendie" -> R.drawable.fire_flame
        "accident" -> R.drawable.car_crash
        else       -> R.drawable.map_pin
    }

    /** Couleur forte de l'icone du type. */
    fun couleurType(type: String): Int = when (type) {
        "medical"  -> R.color.incident_medical
        "securite" -> R.color.incident_securite
        "incendie" -> R.color.incident_incendie
        "accident" -> R.color.incident_accident
        else       -> R.color.incident_autre
    }

    /** Fond clair du cercle d'icone du type. */
    fun couleurTypeFond(type: String): Int = when (type) {
        "medical"  -> R.color.incident_medical_bg
        "securite" -> R.color.incident_securite_bg
        "incendie" -> R.color.incident_incendie_bg
        "accident" -> R.color.incident_accident_bg
        else       -> R.color.incident_autre_bg
    }

    /** Textes de confirmation (titre, message, bouton) pour un changement de statut. */
    fun confirmation(statut: String, attribuee: Boolean = false): Triple<String, String, String> = when (statut) {
        "en_cours"  -> if (attribuee) Triple("Intervention attribuée", "Démarrer cette intervention ?", "Démarrer")
                       else Triple("Prendre en charge", "Prendre en charge cette intervention ?", "Prendre en charge")
        "en_route"  -> Triple("En route", "Vous déclarer en route vers l'incident ?", "Confirmer")
        "sur_place" -> Triple("Sur place", "Vous déclarer arrivé sur place ?", "Confirmer")
        "cloture"   -> Triple("Clôturer", "Clôturer cette intervention ? Cette action est définitive.", "Clôturer")
        "annulee"   -> Triple("Annuler l'intervention", "Annuler cette intervention ? Cette action est définitive.", "Annuler l'intervention")
        else        -> Triple("Confirmer", "Confirmer cette action ?", "Confirmer")
    }

    fun enIntervention(statut: String): Boolean =
        statut == "en_cours" || statut == "en_route" || statut == "sur_place"

    /** Arrivé sur place, il ne reste qu'à clôturer : c'est alors l'action principale. */
    fun aCloturer(statut: String): Boolean = statut == "sur_place"

    /** Statut suivant (valeur, libellé du bouton) pour faire avancer l'intervention, ou null. */
    fun prochainStatut(statut: String, attribuee: Boolean): Pair<String, String>? = when (statut) {
        "en_attente" -> "en_cours" to (if (attribuee) "Démarrer" else "Prendre en charge")
        "en_cours"   -> "en_route" to "Me déclarer en route"
        "en_route"   -> "sur_place" to "Me déclarer sur place"
        else         -> null
    }
}

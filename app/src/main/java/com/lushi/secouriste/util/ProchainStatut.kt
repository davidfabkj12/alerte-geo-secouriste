package com.lushi.secouriste.util

import android.content.Context
import android.widget.Button
import android.widget.Toast
import com.lushi.secouriste.R

/**
 * Confirme un statut accepté par le serveur. Le bouton touché change ou disparaît
 * aussitôt : sans ce message, TalkBack ne lirait que l'action suivante.
 */
fun Context.signalerStatutEnregistre(statut: String) {
    val message = getString(R.string.statut_enregistre, StatutUi.libelleStatut(statut))
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

/** Libellé du bouton d'avancement, décrit comme une étape à venir et non comme le statut atteint. */
fun Button.afficherProchainStatut(statut: String, libelle: String) {
    text = libelle
    // « Prendre en charge » et « Démarrer » nomment déjà une action.
    contentDescription =
        if (statut == "en_cours") null else context.getString(R.string.statut_suivant, libelle)
}

package com.lushi.secouriste.util

import androidx.annotation.StringRes
import com.lushi.secouriste.R
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Raison de demander une confirmation avant d'arrêter le partage de position. */
enum class ConfirmationArretSuivi(@StringRes val message: Int) {
    INTERVENTION_EN_COURS(R.string.arret_suivi_intervention),
    ETAT_INCONNU(R.string.arret_suivi_etat_inconnu)
}

/**
 * Se déconnecter ou passer hors service arrête le partage de position : en pleine
 * intervention, le citoyen ne pourrait plus suivre le secouriste. Renvoie null quand
 * aucune intervention n'est en cours. Sans réponse rapide du serveur, on demande
 * confirmation par prudence.
 */
suspend fun SecouristeRepository.confirmationArretSuivi(
    surAttente: (() -> Unit)? = null
): ConfirmationArretSuivi? = coroutineScope {
    // Ne rien annoncer pour une réponse rapide, ni après une annulation de la vue.
    val signal = surAttente?.let {
        launch {
            delay(DELAI_SIGNAL_MS)
            it()
        }
    }
    val r = try {
        withTimeoutOrNull(DELAI_VERIFICATION_MS) { mesInterventions() }
    } finally {
        signal?.cancel()
    }
    when {
        r !is AuthResult.Success -> ConfirmationArretSuivi.ETAT_INCONNU
        r.data.isEmpty() -> null
        else -> ConfirmationArretSuivi.INTERVENTION_EN_COURS
    }
}

private const val DELAI_SIGNAL_MS = 500L
private const val DELAI_VERIFICATION_MS = 3_000L

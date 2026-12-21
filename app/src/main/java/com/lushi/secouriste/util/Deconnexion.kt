package com.lushi.secouriste.util

import androidx.annotation.StringRes
import com.lushi.secouriste.R
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import kotlinx.coroutines.withTimeoutOrNull

/** Raison de demander une confirmation avant la déconnexion. */
enum class ConfirmationDeconnexion(@StringRes val message: Int) {
    INTERVENTION_EN_COURS(R.string.deconnexion_intervention),
    ETAT_INCONNU(R.string.deconnexion_etat_inconnu)
}

/**
 * Se déconnecter arrête le partage de position : en pleine intervention, le citoyen ne
 * pourrait plus suivre le secouriste. Renvoie null quand aucune intervention n'est en
 * cours. Sans réponse rapide du serveur, on demande confirmation par prudence.
 */
suspend fun SecouristeRepository.confirmationDeconnexion(): ConfirmationDeconnexion? {
    val r = withTimeoutOrNull(DELAI_VERIFICATION_MS) { mesInterventions() }
    return when {
        r !is AuthResult.Success -> ConfirmationDeconnexion.ETAT_INCONNU
        r.data.isEmpty() -> null
        else -> ConfirmationDeconnexion.INTERVENTION_EN_COURS
    }
}

private const val DELAI_VERIFICATION_MS = 3_000L

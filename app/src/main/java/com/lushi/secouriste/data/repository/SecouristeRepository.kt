package com.lushi.secouriste.data.repository

import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.DisponibiliteRequest
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.data.model.PositionRequest
import com.lushi.secouriste.data.model.ProfilSecouriste
import com.lushi.secouriste.data.model.Proposition
import com.lushi.secouriste.data.model.RepondreRequest
import com.lushi.secouriste.data.model.StatutRequest
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.util.messageReseau
import com.lushi.secouriste.util.messageServeur
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

class SecouristeRepository(
    private val apiService: ApiService,
    private val tokenManager: TokenManager
) {

    private fun bearer(): String? = tokenManager.getToken()?.let { "Bearer $it" }

    /** Interventions déjà prises en charge (en_cours/en_route/sur_place). */
    suspend fun mesInterventions(): AuthResult<List<Intervention>> = appel { token ->
        val r = apiService.mesInterventions(token)
        if (r.isSuccessful && r.body()?.success == true) {
            AuthResult.Success(r.body()!!.data ?: emptyList())
        } else {
            AuthResult.Error(messageServeur(r, "Impossible de charger vos interventions"))
        }
    }

    /** Détail d'une alerte (y compris une alerte entrante pas encore prise en charge). */
    suspend fun getAlerte(id: String): AuthResult<Intervention> = appel { token ->
        val r = apiService.getAlerte(token, id)
        if (r.isSuccessful && r.body()?.success == true && r.body()?.data != null) {
            AuthResult.Success(r.body()!!.data!!)
        } else {
            AuthResult.Error(messageServeur(r, "Alerte introuvable"))
        }
    }

    suspend fun majStatut(id: String, statut: String): AuthResult<Unit> = appel(
        erreurReseau = if (statut == "cloture") {
            "Problème réseau. Clôture non confirmée. Vérifiez le statut avant de réessayer."
        } else null
    ) { token ->
        val r = apiService.majStatut(token, id, StatutRequest(statut))
        if (r.isSuccessful && r.body()?.success == true) AuthResult.Success(Unit)
        else AuthResult.Error(messageServeur(r, "Mise à jour impossible"))
    }

    /**
     * Répond à une alerte proposée. 'accepter' la lie au secouriste (il devra ensuite
     * appeler majStatut("en_cours") pour démarrer l'intervention) ; 'decliner' trace le
     * refus côté audit et relance le dispatch vers le candidat suivant.
     */
    suspend fun repondre(id: String, decision: String): AuthResult<Unit> = appel { token ->
        val r = apiService.repondre(token, id, RepondreRequest(decision))
        if (r.isSuccessful && r.body()?.success == true) AuthResult.Success(Unit)
        else AuthResult.Error(messageServeur(r, "Réponse non enregistrée"))
    }

    /** Propositions en attente de réponse (récupération après redémarrage / notif manquée). */
    suspend fun mesPropositions(): AuthResult<List<Proposition>> = appel { token ->
        val r = apiService.mesPropositions(token)
        if (r.isSuccessful && r.body()?.success == true) {
            AuthResult.Success(r.body()!!.data ?: emptyList())
        } else {
            AuthResult.Error(messageServeur(r, "Propositions indisponibles"))
        }
    }

    suspend fun majPosition(lat: Double, lng: Double): AuthResult<Unit> = appel { token ->
        val r = apiService.majPosition(token, PositionRequest(lat, lng))
        if (r.isSuccessful && r.body()?.success == true) AuthResult.Success(Unit)
        else AuthResult.Error(messageServeur(r, "Position non transmise"))
    }

    suspend fun majDisponibilite(statut: String): AuthResult<Unit> = appel { token ->
        val r = apiService.majDisponibilite(token, DisponibiliteRequest(statut))
        if (r.isSuccessful && r.body()?.success == true) AuthResult.Success(Unit)
        else AuthResult.Error(messageServeur(r, "Changement de disponibilité impossible"))
    }

    /**
     * Demande une disponibilité et renvoie celle à afficher. Après un échec, seul le
     * serveur sait s'il propose encore des alertes : on relit son état (la demande a pu
     * passer malgré une réponse perdue). S'il reste injoignable, on garde [actuelle].
     */
    suspend fun changerDisponibilite(demandee: Boolean, actuelle: Boolean): Disponibilite {
        val r = majDisponibilite(if (demandee) "en_service" else "hors_service")
        if (r !is AuthResult.Error) return Disponibilite(demandee)
        val profil = withTimeoutOrNull(DELAI_RELECTURE_MS) { monProfil() }
        val statut = (profil as? AuthResult.Success)?.data?.statut
        // en_intervention compte comme disponible, comme au lancement de l'application.
        val reelle = if (statut == null) actuelle else statut != "hors_service"
        return Disponibilite(reelle, r.message.takeIf { statut == null || reelle != demandee })
    }

    /** Profil du secouriste connecté (identité + organisation). */
    suspend fun monProfil(): AuthResult<ProfilSecouriste> = appel { token ->
        val r = apiService.monProfil(token)
        if (r.isSuccessful && r.body()?.success == true && r.body()?.data != null) {
            AuthResult.Success(r.body()!!.data!!)
        } else {
            AuthResult.Error(messageServeur(r, "Profil indisponible"))
        }
    }

    /** Interventions passées (clôturées / annulées). */
    suspend fun monHistorique(): AuthResult<List<Intervention>> = appel { token ->
        val r = apiService.monHistorique(token)
        if (r.isSuccessful && r.body()?.success == true) {
            AuthResult.Success(r.body()!!.data ?: emptyList())
        } else {
            AuthResult.Error(messageServeur(r, "Historique indisponible"))
        }
    }

    /** Dépose le rapport d'intervention (texte et/ou PDF déjà préparé en MultipartBody.Part). */
    suspend fun envoyerRapport(id: String, texte: String, fichier: MultipartBody.Part?): AuthResult<Unit> = appel(
        erreurReseau = "Envoi du rapport non confirmé. Vérifiez votre connexion et réessayez l’envoi."
    ) { token ->
        val texteBody = texte.toRequestBody("text/plain".toMediaTypeOrNull())
        val r = apiService.envoyerRapport(token, id, texteBody, fichier)
        if (r.isSuccessful && r.body()?.success == true) AuthResult.Success(Unit)
        else AuthResult.Error(messageServeur(r, "Rapport non envoyé"))
    }

    /** Télécharge le PDF du rapport (octets bruts). */
    suspend fun telechargerRapport(id: String): AuthResult<ByteArray> = appel { token ->
        val r = apiService.telechargerRapport(token, id)
        val corps = r.body()
        if (r.isSuccessful && corps != null) AuthResult.Success(corps.bytes())
        else AuthResult.Error("PDF indisponible")  // corps binaire : pas de message JSON
    }

    private suspend fun <T> appel(
        erreurReseau: String? = null,
        bloc: suspend (token: String) -> AuthResult<T>
    ): AuthResult<T> {
        return try {
            val token = bearer() ?: return AuthResult.Error("Session expirée, reconnectez-vous")
            bloc(token)
        } catch (e: IOException) {
            // Sans réponse, le serveur peut déjà avoir enregistré la demande.
            AuthResult.Error(erreurReseau ?: messageReseau(e))
        } catch (e: Exception) {
            AuthResult.Error(messageReseau(e))
        }
    }

    private companion object {
        const val DELAI_RELECTURE_MS = 5000L
    }
}

/** Disponibilité à afficher, avec le message à montrer si la demande n'a pas abouti. */
data class Disponibilite(val enService: Boolean, val erreur: String? = null)

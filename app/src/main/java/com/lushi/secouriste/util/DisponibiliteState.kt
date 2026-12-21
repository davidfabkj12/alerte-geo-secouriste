package com.lushi.secouriste.util

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.lushi.secouriste.data.repository.SecouristeRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Disponibilité du secouriste, partagée entre l'écran Profil (qui la modifie via le
 * switch) et MainActivity (qui démarre / arrête le suivi GPS en conséquence).
 *
 * Hors service tant que MainActivity n'a pas déterminé l'état réel : « en service »
 * juste après une connexion, sinon l'état enregistré côté serveur (ou, hors réseau,
 * la dernière valeur connue). Ouvrir l'app ne remet plus en service un secouriste
 * qui s'était déclaré hors service. Même pattern singleton que [MqttManager]/[SessionManager].
 */
object DisponibiliteState {
    private val _enService = MutableLiveData(false)
    val enService: LiveData<Boolean> = _enService

    /**
     * true une fois l'état réel déterminé dans ce processus. Un processus tué puis
     * recréé par Android repart à false : MainActivity relit alors l'état, au lieu
     * de rester sur la valeur par défaut (qui arrêterait le service en cours).
     */
    var initialise = false
        private set

    fun definir(actif: Boolean) {
        initialise = true
        if (_enService.value != actif) _enService.value = actif
    }

    /**
     * Demande un changement au serveur puis applique la disponibilité obtenue. Renvoie le
     * message d'erreur éventuel. Va au bout même si l'écran se ferme : sinon le serveur
     * pourrait changer d'état sans que l'application le sache.
     */
    suspend fun demander(repository: SecouristeRepository, actif: Boolean, actuelle: Boolean): String? =
        withContext(NonCancellable) {
            val obtenue = repository.changerDisponibilite(actif, actuelle)
            // Session fermée entre-temps : ne pas marquer l'état comme déjà déterminé.
            if (initialise) definir(obtenue.enService)
            obtenue.erreur
        }

    /** Fin de session : le prochain compte connecté repartira d'un état à déterminer. */
    fun reinitialiser() {
        _enService.value = false
        initialise = false
    }
}

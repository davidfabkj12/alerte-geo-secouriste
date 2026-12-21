package com.lushi.secouriste.util

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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

    /** Les changements partent un par un : le dernier demandé est le dernier enregistré. */
    private val envoi = Mutex()

    /** Change à chaque passage hors service imposé : les réponses antérieures sont ignorées. */
    private var epoque = 0

    /** Passage hors service imposé par l'application, pas encore enregistré par le serveur. */
    var horsServiceAConfirmer = false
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
            val depart = epoque
            envoi.withLock {
                val obtenue = repository.changerDisponibilite(actif, actuelle)
                // Session fermée ou hors service imposé entre-temps : réponse périmée.
                if (!initialise || depart != epoque) return@withLock null
                if (obtenue.erreur == null) horsServiceAConfirmer = false
                definir(obtenue.enService)
                obtenue.erreur
            }
        }

    /**
     * Passe hors service sans attendre le serveur, quand l'application ne peut plus
     * recevoir d'alertes (localisation refusée). À faire suivre de [confirmerHorsService].
     */
    fun imposerHorsService() {
        epoque++
        horsServiceAConfirmer = true
        definir(false)
    }

    /**
     * Envoie le passage hors service jusqu'à ce que le serveur l'enregistre : d'ici là, il
     * propose encore des alertes à ce secouriste, et chacune attend une réponse pour rien.
     * [surEchec] est appelé au premier échec seulement.
     */
    suspend fun confirmerHorsService(repository: SecouristeRepository, surEchec: () -> Unit) {
        val depart = epoque
        var attente = PREMIERE_ATTENTE_MS
        while (horsServiceAConfirmer && depart == epoque) {
            withContext(NonCancellable) {
                envoi.withLock {
                    if (!horsServiceAConfirmer || depart != epoque) return@withLock
                    val r = repository.majDisponibilite("hors_service")
                    if (r is AuthResult.Success && depart == epoque) horsServiceAConfirmer = false
                }
            }
            if (!horsServiceAConfirmer || depart != epoque) return
            if (attente == PREMIERE_ATTENTE_MS) surEchec()
            delay(attente)
            attente = (attente * 2).coerceAtMost(ATTENTE_MAX_MS)
        }
    }

    /** Fin de session : le prochain compte connecté repartira d'un état à déterminer. */
    fun reinitialiser() {
        epoque++
        horsServiceAConfirmer = false
        _enService.value = false
        initialise = false
    }

    private const val PREMIERE_ATTENTE_MS = 5_000L
    private const val ATTENTE_MAX_MS = 60_000L
}

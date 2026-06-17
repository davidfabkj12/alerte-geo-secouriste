package com.lushi.secouriste.util

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

/**
 * Disponibilité du secouriste, partagée entre l'écran Profil (qui la modifie via le
 * switch) et MainActivity (qui démarre / arrête le suivi GPS en conséquence).
 *
 * `en_service` par défaut : ouvrir l'app = se rendre disponible (comportement repris
 * de l'ancien switch coché par défaut). Même pattern singleton que [MqttManager]/[SessionManager].
 */
object DisponibiliteState {
    private val _enService = MutableLiveData(true)
    val enService: LiveData<Boolean> = _enService

    fun definir(actif: Boolean) {
        if (_enService.value != actif) _enService.value = actif
    }
}

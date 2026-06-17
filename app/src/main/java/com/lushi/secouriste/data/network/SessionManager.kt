package com.lushi.secouriste.data.network

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData

/**
 * Signale une expiration de session (token invalide/expiré, ou compte suspendu).
 * Émis par [SessionExpiryInterceptor] sur un 401 d'une requête authentifiée ; observé
 * par l'activité hôte pour déconnecter et revenir au login.
 */
object SessionManager {

    private val _expiree = MutableLiveData(false)
    val expiree: LiveData<Boolean> = _expiree

    fun signalerExpiration() = _expiree.postValue(true)
    fun consommer() { _expiree.value = false }
}

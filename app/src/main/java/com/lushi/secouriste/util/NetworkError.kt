package com.lushi.secouriste.util

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Traduit une exception en message utilisateur clair (français). */
fun messageReseau(e: Throwable): String = when (e) {
    is SocketTimeoutException ->
        "Le serveur met trop de temps à répondre. Réessayez."
    is UnknownHostException, is ConnectException ->
        "Serveur injoignable. Vérifiez votre connexion."
    is IOException ->
        "Problème de connexion réseau. Réessayez."
    else ->
        "Une erreur inattendue s'est produite. Réessayez."
}

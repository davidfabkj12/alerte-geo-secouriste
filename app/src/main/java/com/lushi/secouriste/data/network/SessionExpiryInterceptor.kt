package com.lushi.secouriste.data.network

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Détecte les 401 sur les requêtes authentifiées (en-tête Authorization présent) et
 * signale une expiration de session. Exclut les 401 de `auth/login` (mauvais identifiants).
 */
class SessionExpiryInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val response = chain.proceed(request)
        if (response.code == 401 && request.header("Authorization") != null) {
            SessionManager.signalerExpiration()
        }
        return response
    }
}

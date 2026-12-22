package com.lushi.secouriste.data.network

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.lushi.secouriste.ui.disparitions.EvenementDisparition
import com.lushi.secouriste.BuildConfig
import com.lushi.secouriste.data.model.MqttIdentifiants
import com.lushi.secouriste.data.model.NotificationSecouriste
import com.lushi.secouriste.util.NotificationHelper
import org.eclipse.paho.client.mqttv3.IMqttActionListener
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.IMqttToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence

/**
 * Client MQTT du secouriste. S'abonne à `notifications/secouriste/{userId}` (QoS 1)
 * pour recevoir en temps réel : une alerte proposée (type='nouvelle_alerte'), une
 * proposition expirée, une alerte liée, ou l'annulation d'une alerte (statut='annulee').
 * Avec ses identifiants personnels, il ne peut lire que ce topic.
 *
 * Client Paho « pur » ([MqttAsyncClient]) : MqttAndroidClient plante sur Android 12+.
 */
object MqttManager {

    private const val TAG = "MqttManagerSec"
    private const val DELAI_RELANCE_INITIAL_MS = 2_000L
    private const val DELAI_RELANCE_MAX_MS = 60_000L

    private val gson = Gson()

    // Le service est le seul consommateur des disparitions. Ne jamais écraser
    // une proposition SOS encore en attente dans le LiveData des interventions.
    var surDisparition: ((EvenementDisparition) -> Unit)? = null

    private var client: MqttAsyncClient? = null
    private var userId: String? = null
    private var identifiantsCourants: MqttIdentifiants? = null

    /** Contexte applicatif, pour poster les notifications systeme (alertes assignees). */
    private var appContext: Context? = null

    // Paho ne se reconnecte tout seul qu'APRÈS une première connexion réussie : si le
    // broker est injoignable au démarrage du service (réseau absent, coupure), on
    // réessaie nous-mêmes, avec un délai qui double jusqu'à 1 min.
    private val relance = Handler(Looper.getMainLooper())
    private val fermetures = Handler(Looper.getMainLooper())
    private var delaiRelanceMs = DELAI_RELANCE_INITIAL_MS
    private var optionsCourantes: MqttConnectOptions? = null
    // Une première connexion a réussi : Paho gère alors lui-même les reconnexions.
    private var dejaConnecte = false

    private val _connecte = MutableLiveData(false)
    val connecte: LiveData<Boolean> = _connecte

    private val _notification = MutableLiveData<NotificationSecouriste?>()
    val notification: LiveData<NotificationSecouriste?> = _notification

    /**
     * Appelé, sur le fil de Paho, quand le broker ferme une connexion établie sans que
     * l'app l'ait demandé : réseau coupé, broker redémarré, ou compte retiré du broker
     * (suspension, suppression). Jamais après [deconnecter].
     */
    @Volatile
    var surCoupure: (() -> Unit)? = null

    private fun topic(uid: String) = "notifications/secouriste/$uid"

    /**
     * [identifiants] : compte MQTT personnel (reçu au login). null : repli sur les
     * identifiants partagés de la configuration (broker en ligne à compte unique).
     */
    fun connecter(
        context: Context,
        uid: String,
        identifiants: MqttIdentifiants?,
        urlBroker: String = ApiClient.BROKER_URL
    ) {
        appContext = context.applicationContext
        // Client du même compte, connecté OU en cours de (re)connexion : on le garde.
        // Le remplacer en pleine connexion laissait l'ancien vivant (voir deconnecter).
        if (clientAConserver(client != null, userId, identifiantsCourants, uid, identifiants)) return
        deconnecter()
        userId = uid
        identifiantsCourants = identifiants

        // clientId STABLE (sans horodatage) : indispensable pour que le broker
        // reprenne la session persistante et délivre les messages QoS 1 mis en
        // file pendant une coupure réseau. (Le broker du projet impose de toute
        // façon le nom d'utilisateur comme clientId.)
        val clientId = "secouriste-$uid"
        val nouveau = try {
            MqttAsyncClient(urlBroker, clientId, MemoryPersistence())
        } catch (e: MqttException) {
            Log.e(TAG, "Création du client MQTT impossible", e); return
        }

        nouveau.setCallback(object : MqttCallbackExtended {
            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                // Client remplacé entre-temps : il ne doit pas disputer la session
                // (même clientId) au client courant.
                // Fermé hors du fil des callbacks de Paho, où il ne peut pas s'arrêter lui-même.
                if (client !== nouveau) { fermetures.post { fermer(nouveau) }; return }
                dejaConnecte = true
                _connecte.postValue(true)
                sAbonner(uid)
            }
            override fun connectionLost(cause: Throwable?) {
                if (client !== nouveau) return
                Log.w(TAG, "Connexion MQTT perdue", cause); _connecte.postValue(false)
                surCoupure?.invoke()
            }
            override fun messageArrived(topic: String?, message: MqttMessage?) {
                val charge = message?.payload?.toString(Charsets.UTF_8) ?: return
                try {
                    val objet = gson.fromJson(charge, JsonObject::class.java) ?: return
                    if (objet.has("disparition_id")) {
                        val evenement = EvenementDisparition.lire(objet) ?: return
                        fermetures.post {
                            if (client === nouveau && topic == topic(uid)) surDisparition?.invoke(evenement)
                        }
                        return
                    }
                    val notif = gson.fromJson(objet, NotificationSecouriste::class.java)
                    if (notif != null) {
                        // Repère de mesure (test C, bout en bout) : horodatage de
                        // l'appareil à la réception de la proposition. Lu par adb logcat
                        // (tests-terrain/). Builds debug uniquement.
                        if (BuildConfig.DEBUG && notif.type == "nouvelle_alerte") {
                            Log.i("MesureTestC", "reception id=${notif.alerte_id} ts=${System.currentTimeMillis()}")
                        }
                        _notification.postValue(notif)
                        // Notification systeme (marche aussi app en arriere-plan) a la
                        // reception d'une nouvelle alerte assignee par le systeme.
                        if (notif.type == "nouvelle_alerte") {
                            appContext?.let { NotificationHelper.notifierNouvelleAlerte(it, notif) }
                        }
                    }
                } catch (e: Exception) {
                    // Pas de contenu dans le journal : il contient la position du citoyen.
                    Log.e(TAG, "Notification illisible", e)
                }
            }
            override fun deliveryComplete(token: IMqttDeliveryToken?) { /* non utilisé */ }
        })

        val options = MqttConnectOptions().apply {
            // Session persistante : le broker conserve l'abonnement et met en
            // file les messages QoS 1 émis pendant une déconnexion temporaire,
            // puis les délivre à la reconnexion (résilience aux coupures réseau).
            isCleanSession = false
            isAutomaticReconnect = true
            connectionTimeout = 10
            keepAliveInterval = 30
            val user = identifiants?.username ?: ApiClient.MQTT_USER
            val pass = identifiants?.password ?: ApiClient.MQTT_PASS
            if (user.isNotEmpty()) {
                userName = user
                password = pass.toCharArray()
            }
        }

        client = nouveau
        optionsCourantes = options
        dejaConnecte = false
        delaiRelanceMs = DELAI_RELANCE_INITIAL_MS
        tenterConnexion(nouveau, options)
    }

    /**
     * Le réseau vient de revenir : reconnexion IMMÉDIATE, au lieu d'attendre le
     * prochain essai programmé (jusqu'à 1 min ici, 2 min dans Paho). Une proposition
     * d'alerte n'attend que 45 s : chaque seconde compte.
     */
    fun reseauRetabli() {
        val c = client ?: return
        val options = optionsCourantes ?: return
        if (c.isConnected) return
        relance.removeCallbacksAndMessages(null)
        delaiRelanceMs = DELAI_RELANCE_INITIAL_MS
        if (dejaConnecte) {
            try {
                c.reconnect()
            } catch (e: MqttException) {
                // Reconnexion déjà en cours côté Paho : rien à faire.
            }
        } else {
            tenterConnexion(c, options)
        }
    }

    private fun tenterConnexion(c: MqttAsyncClient, options: MqttConnectOptions) {
        try {
            c.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {
                    delaiRelanceMs = DELAI_RELANCE_INITIAL_MS
                }

                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    Log.w(TAG, "Connexion au broker impossible (${ApiClient.BROKER_URL})", exception)
                    _connecte.postValue(false)
                    planifierRelance(c, options)
                }
            })
        } catch (e: MqttException) {
            Log.e(TAG, "Connexion au broker impossible (${ApiClient.BROKER_URL})", e)
            planifierRelance(c, options)
        }
    }

    private fun planifierRelance(c: MqttAsyncClient, options: MqttConnectOptions) {
        val delai = delaiRelanceMs
        delaiRelanceMs = (delaiRelanceMs * 2).coerceAtMost(DELAI_RELANCE_MAX_MS)
        relance.postDelayed({
            // Toujours le client courant, et pas déjà reconnecté entre-temps.
            if (client === c && !c.isConnected) tenterConnexion(c, options)
        }, delai)
    }

    private fun sAbonner(uid: String) {
        try {
            client?.subscribe(topic(uid), 1)
        } catch (e: MqttException) {
            Log.e(TAG, "Abonnement au topic impossible", e)
        }
    }

    fun consommerNotification() { _notification.value = null }

    fun deconnecter() {
        relance.removeCallbacksAndMessages(null)
        val actuel = client ?: return
        client = null
        optionsCourantes = null
        fermer(actuel)
        userId = null
        identifiantsCourants = null
        _connecte.postValue(false)
    }

    /**
     * Arrête [c] quel que soit son état. close() sans forçage échoue pendant une
     * connexion (32110) : le client restait alors actif, se reconnectait tout seul et
     * s'éjectait en boucle avec son remplaçant, qui porte le même clientId.
     */
    private fun fermer(c: MqttAsyncClient) {
        try {
            // Sans attente ni paquet DISCONNECT (aucun message « testament » n'est
            // configuré) : le broker voit la connexion se fermer, la session reste conservée.
            c.disconnectForcibly(0, 0, false)
        } catch (_: MqttException) {
            // Déjà déconnecté.
        }
        try {
            c.close(true)
        } catch (e: MqttException) {
            Log.w(TAG, "Fermeture MQTT non propre", e)
        }
    }

    /** Un client existe déjà pour ce compte et ces identifiants : inutile de le recréer. */
    internal fun clientAConserver(
        clientExiste: Boolean,
        uidCourant: String?,
        identifiantsCourants: MqttIdentifiants?,
        uid: String,
        identifiants: MqttIdentifiants?
    ): Boolean = clientExiste && uidCourant == uid && identifiantsCourants == identifiants
}

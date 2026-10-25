package com.lushi.secouriste.data.network

import android.content.Context
import android.util.Log
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import com.google.gson.Gson
import com.lushi.secouriste.BuildConfig
import com.lushi.secouriste.data.model.NotificationSecouriste
import com.lushi.secouriste.util.NotificationHelper
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken
import org.eclipse.paho.client.mqttv3.MqttAsyncClient
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended
import org.eclipse.paho.client.mqttv3.MqttConnectOptions
import org.eclipse.paho.client.mqttv3.MqttException
import org.eclipse.paho.client.mqttv3.MqttMessage
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence

/**
 * Client MQTT du secouriste. S'abonne à `notifications/secouriste/{userId}` (QoS 1)
 * pour recevoir en temps réel : une nouvelle alerte assignée (type='nouvelle_alerte')
 * ou l'annulation par le citoyen d'une alerte prise en charge (statut='annulee').
 *
 * Client Paho « pur » ([MqttAsyncClient]) : MqttAndroidClient plante sur Android 12+.
 */
object MqttManager {

    private const val TAG = "MqttManagerSec"
    private val gson = Gson()

    private var client: MqttAsyncClient? = null
    private var userId: String? = null

    /** Contexte applicatif, pour poster les notifications systeme (alertes assignees). */
    private var appContext: Context? = null

    private val _connecte = MutableLiveData(false)
    val connecte: LiveData<Boolean> = _connecte

    private val _notification = MutableLiveData<NotificationSecouriste?>()
    val notification: LiveData<NotificationSecouriste?> = _notification

    private fun topic(uid: String) = "notifications/secouriste/$uid"

    fun connecter(context: Context, uid: String) {
        appContext = context.applicationContext
        if (client?.isConnected == true && userId == uid) return
        deconnecter()
        userId = uid

        // clientId STABLE (sans horodatage) : indispensable pour que le broker
        // reprenne la session persistante et délivre les messages QoS 1 mis en
        // file pendant une coupure réseau. Un utilisateur = une connexion vive.
        val clientId = "secouriste-$uid"
        val nouveau = try {
            MqttAsyncClient(ApiClient.BROKER_URL, clientId, MemoryPersistence())
        } catch (e: MqttException) {
            Log.e(TAG, "Création du client MQTT impossible", e); return
        }

        nouveau.setCallback(object : MqttCallbackExtended {
            override fun connectComplete(reconnect: Boolean, serverURI: String?) {
                _connecte.postValue(true)
                sAbonner(uid)
            }
            override fun connectionLost(cause: Throwable?) {
                Log.w(TAG, "Connexion MQTT perdue", cause); _connecte.postValue(false)
            }
            override fun messageArrived(topic: String?, message: MqttMessage?) {
                val charge = message?.payload?.toString(Charsets.UTF_8) ?: return
                try {
                    val notif = gson.fromJson(charge, NotificationSecouriste::class.java)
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
                    Log.e(TAG, "Notification illisible : $charge", e)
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
            // Authentification requise par les brokers en ligne (HiveMQ Cloud).
            // Vide en local Mosquitto : on n'ajoute rien dans ce cas.
            if (ApiClient.MQTT_USER.isNotEmpty()) {
                userName = ApiClient.MQTT_USER
                password = ApiClient.MQTT_PASS.toCharArray()
            }
        }

        client = nouveau
        try {
            nouveau.connect(options)
        } catch (e: MqttException) {
            Log.e(TAG, "Connexion au broker impossible (${ApiClient.BROKER_URL})", e)
            _connecte.postValue(false)
        }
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
        val actuel = client ?: return
        try {
            if (actuel.isConnected) actuel.disconnect()
            actuel.close()
        } catch (e: MqttException) {
            Log.w(TAG, "Fermeture MQTT non propre", e)
        }
        client = null
        userId = null
        _connecte.postValue(false)
    }
}

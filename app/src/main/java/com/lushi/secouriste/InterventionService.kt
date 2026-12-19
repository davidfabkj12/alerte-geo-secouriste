package com.lushi.secouriste

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.data.network.MqttManager
import com.lushi.secouriste.data.repository.AuthRepository
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Service de premier plan actif tant que le secouriste est « en service ». Il maintient
 * vivants, même app fermée : la connexion MQTT (réception des alertes proposées →
 * notification système via [MqttManager]) et le partage de position GPS. Notification
 * permanente non balayable.
 *
 * GPS adaptatif (batterie et forfait data) :
 * - en intervention : haute précision toutes les ~8 s (le citoyen suit le secouriste) ;
 * - sinon : précision « équilibrée » toutes les ~60 s, suffisante pour le dispatch.
 */
class InterventionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var fused: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private lateinit var repository: SecouristeRepository
    private lateinit var tokenManager: TokenManager
    private var modeIntervention: Boolean? = null
    private var auPremierPlan = false

    // Retour du réseau → reconnexion MQTT immédiate (le service vit même app fermée).
    private val surveillanceReseau = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            android.os.Handler(Looper.getMainLooper()).post { MqttManager.reseauRetabli() }
        }
    }

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        tokenManager = TokenManager(this)
        repository = SecouristeRepository(
            ApiClient.retrofit.create(ApiService::class.java), tokenManager
        )
        auPremierPlan = demarrerForeground()
        if (!auPremierPlan) {
            stopSelf()
            return
        }
        try {
            getSystemService(ConnectivityManager::class.java)?.registerDefaultNetworkCallback(surveillanceReseau)
        } catch (e: Exception) {
            Log.w(TAG, "Surveillance du réseau impossible", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!auPremierPlan) return START_NOT_STICKY
        connecterTempsReel()
        if (intent?.hasExtra(EXTRA_EN_INTERVENTION) == true) {
            configurerGps(intent.getBooleanExtra(EXTRA_EN_INTERVENTION, false))
        } else {
            // Démarrage simple ou redémarrage par le système (START_STICKY, intent
            // null) : on déduit le mode des interventions en cours côté serveur.
            if (modeIntervention == null) configurerGps(false)
            scope.launch {
                val r = repository.mesInterventions()
                if (r is AuthResult.Success) configurerGps(r.data.isNotEmpty())
            }
        }
        return START_STICKY
    }

    /** (Re)connecte le temps réel avec les identifiants MQTT personnels — idempotent. */
    private fun connecterTempsReel() {
        val uid = tokenManager.getUserId() ?: return
        val dejaRecus = tokenManager.getMqttIdentifiants()
        if (dejaRecus != null) {
            MqttManager.connecter(applicationContext, uid, dejaRecus)
            return
        }
        scope.launch {
            val repo = AuthRepository(ApiClient.retrofit.create(ApiService::class.java), tokenManager)
            MqttManager.connecter(applicationContext, uid, repo.identifiantsMqtt())
        }
    }

    /**
     * Passe au premier plan avec le type « location ». Depuis Android 14, ce type
     * exige la permission de localisation : sans elle, startForeground lève une
     * SecurityException (même sans type, le type du manifeste s'applique). On ne
     * démarre donc le service qu'une fois la permission accordée (voir [demarrer]),
     * et si elle a été retirée entre-temps, on s'arrête au lieu de planter.
     */
    private fun demarrerForeground(): Boolean {
        creerCanal()
        val pending = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CANAL_SERVICE)
            .setSmallIcon(R.drawable.shield)
            .setColor(ContextCompat.getColor(this, R.color.primary))
            .setContentTitle(getString(R.string.service_titre))
            .setContentText(getString(R.string.service_texte))
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pending)
            .build()
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Service de premier plan impossible (permission de localisation ?)", e)
            false
        }
    }

    private fun configurerGps(enIntervention: Boolean) {
        if (modeIntervention == enIntervention && locationCallback != null) return
        if (!permissionLocalisation(this)) return
        locationCallback?.let { fused.removeLocationUpdates(it) }
        modeIntervention = enIntervention

        val requete = if (enIntervention) {
            LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8_000L)
                .setMinUpdateIntervalMillis(5_000L).build()
        } else {
            LocationRequest.Builder(Priority.PRIORITY_BALANCED_POWER_ACCURACY, 60_000L)
                .setMinUpdateIntervalMillis(30_000L).build()
        }
        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc: Location = result.lastLocation ?: return
                scope.launch { repository.majPosition(loc.latitude, loc.longitude) }
            }
        }
        locationCallback = callback
        try {
            fused.requestLocationUpdates(requete, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            locationCallback = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (auPremierPlan) {
            try {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(surveillanceReseau)
            } catch (_: Exception) { /* jamais enregistré */ }
        }
        locationCallback?.let { fused.removeLocationUpdates(it) }
        locationCallback = null
        scope.cancel()
        // MQTT reste géré par MqttManager (déconnecté à la déconnexion du compte).
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun creerCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        // Recréer un canal existant ne met à jour que son nom et sa description : les
        // réglages choisis par l'utilisateur (son, importance, blocage) sont conservés.
        mgr.createNotificationChannel(
            NotificationChannel(
                CANAL_SERVICE,
                getString(R.string.canal_service_nom),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.canal_service_desc) }
        )
    }

    companion object {
        private const val TAG = "InterventionService"
        private const val CANAL_SERVICE = "secouriste_service"
        private const val NOTIF_ID = 42
        private const val EXTRA_EN_INTERVENTION = "en_intervention"

        fun permissionLocalisation(context: Context): Boolean =
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED

        /**
         * Démarre le service, seulement si la localisation est autorisée (sinon
         * Android 14+ refuse le service de premier plan de type « location »).
         * Renvoie false si la permission manque : à l'appelant de la demander.
         */
        fun demarrer(context: Context): Boolean {
            if (!permissionLocalisation(context)) return false
            ContextCompat.startForegroundService(
                context, Intent(context, InterventionService::class.java)
            )
            return true
        }

        /**
         * Signale si le secouriste a une intervention en cours, pour adapter la
         * fréquence et la précision du GPS. Sans effet si le service ne tourne pas
         * (hors service) : on ne le démarre pas pour ça.
         */
        fun signalerIntervention(context: Context, enIntervention: Boolean, enService: Boolean) {
            if (!enService || !permissionLocalisation(context)) return
            ContextCompat.startForegroundService(
                context,
                Intent(context, InterventionService::class.java)
                    .putExtra(EXTRA_EN_INTERVENTION, enIntervention)
            )
        }

        fun arreter(context: Context) {
            context.stopService(Intent(context, InterventionService::class.java))
        }
    }
}

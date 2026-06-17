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
import android.os.Build
import android.os.IBinder
import android.os.Looper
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
import com.lushi.secouriste.data.repository.SecouristeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Service de premier plan actif tant que le secouriste est « en service ». Il maintient
 * vivants, même app fermée : la connexion MQTT (réception des alertes assignées →
 * notification système via [MqttManager]) et le partage de position GPS (le citoyen voit
 * le secouriste se déplacer). Notification permanente non balayable.
 */
class InterventionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var fused: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null
    private lateinit var repository: SecouristeRepository

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
        repository = SecouristeRepository(
            ApiClient.retrofit.create(ApiService::class.java), TokenManager(this)
        )
        demarrerForeground()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // (Re)connecte le temps réel et (re)démarre le GPS — idempotent.
        TokenManager(this).getUserId()?.let { MqttManager.connecter(applicationContext, it) }
        demarrerGps()
        return START_STICKY
    }

    private fun demarrerForeground() {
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
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (e: Exception) {
            // Sur certaines versions, le type location exige la permission : repli sans type.
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun demarrerGps() {
        if (locationCallback != null) return
        val accorde = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!accorde) return
        val requete = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8000L)
            .setMinUpdateIntervalMillis(5000L).build()
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc: Location = result.lastLocation ?: return
                scope.launch { repository.majPosition(loc.latitude, loc.longitude) }
            }
        }
        try {
            fused.requestLocationUpdates(requete, locationCallback!!, Looper.getMainLooper())
        } catch (e: SecurityException) {
            locationCallback = null
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        locationCallback?.let { fused.removeLocationUpdates(it) }
        locationCallback = null
        scope.cancel()
        // MQTT reste géré par MqttManager (déconnecté à la déconnexion du compte).
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun creerCanal() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = getSystemService(NotificationManager::class.java) ?: return
        if (mgr.getNotificationChannel(CANAL_SERVICE) != null) return
        mgr.createNotificationChannel(
            NotificationChannel(
                CANAL_SERVICE,
                getString(R.string.canal_service_nom),
                NotificationManager.IMPORTANCE_LOW
            ).apply { description = getString(R.string.canal_service_desc) }
        )
    }

    companion object {
        private const val CANAL_SERVICE = "secouriste_service"
        private const val NOTIF_ID = 42

        fun demarrer(context: Context) {
            ContextCompat.startForegroundService(
                context, Intent(context, InterventionService::class.java)
            )
        }

        fun arreter(context: Context) {
            context.stopService(Intent(context, InterventionService::class.java))
        }
    }
}

package com.lushi.secouriste

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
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
import com.lushi.secouriste.data.network.SessionManager
import com.lushi.secouriste.data.repository.SecouristeRepository
import com.lushi.secouriste.databinding.ActivityMainBinding
import com.lushi.secouriste.util.DisponibiliteState
import kotlinx.coroutines.launch

/**
 * Hôte des onglets (Interventions / Profil) + logique transverse :
 * connexion MQTT, déconnexion sur session expirée (401) et suivi GPS piloté par
 * la disponibilité ([DisponibiliteState], modifiée depuis le Profil).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var tokenManager: TokenManager
    private lateinit var repository: SecouristeRepository

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true &&
            DisponibiliteState.enService.value == true
        ) {
            demarrerSuiviPosition()
        }
    }

    private val permissionNotifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* refus possible : les alertes ne s'afficheront pas en notif, sans planter */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        tokenManager = TokenManager(this)
        repository = SecouristeRepository(
            ApiClient.retrofit.create(ApiService::class.java), tokenManager
        )

        val navHostFragment = supportFragmentManager
            .findFragmentById(R.id.nav_host_fragment) as NavHostFragment
        binding.bottomNav.setupWithNavController(navHostFragment.navController)

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        // Le suivi GPS suit la disponibilité (modifiée depuis le Profil).
        DisponibiliteState.enService.observe(this) { actif ->
            if (actif) demanderPositionEtSuivre() else arreterSuiviPosition()
        }

        // Session expirée / compte suspendu (401) : déconnexion + retour Login.
        SessionManager.expiree.observe(this) { expiree ->
            if (expiree) { SessionManager.consommer(); deconnecterSession() }
        }

        // Connexion temps réel pour recevoir les nouvelles alertes assignées.
        tokenManager.getUserId()?.let { MqttManager.connecter(this, it) }

        demanderPermissionNotifications()

        // Au premier lancement : se mettre en service (ouvrir l'app = disponible).
        if (savedInstanceState == null) {
            DisponibiliteState.definir(true)
            lifecycleScope.launch { repository.majDisponibilite("en_service") }
        }
    }

    // ── Suivi de position (le citoyen voit le secouriste se déplacer) ──────────

    private fun demanderPositionEtSuivre() {
        val accorde = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (accorde) demarrerSuiviPosition()
        else permissionLauncher.launch(
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        )
    }

    private fun demarrerSuiviPosition() {
        if (locationCallback != null) return // déjà actif
        val requete = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 8000L)
            .setMinUpdateIntervalMillis(5000L).build()
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc: Location = result.lastLocation ?: return
                lifecycleScope.launch { repository.majPosition(loc.latitude, loc.longitude) }
            }
        }
        try {
            fusedLocationClient.requestLocationUpdates(requete, locationCallback!!, mainLooper)
        } catch (e: SecurityException) {
            locationCallback = null
        }
    }

    private fun arreterSuiviPosition() {
        locationCallback?.let { fusedLocationClient.removeLocationUpdates(it) }
        locationCallback = null
    }

    override fun onDestroy() {
        super.onDestroy()
        arreterSuiviPosition()
    }

    /** Demande POST_NOTIFICATIONS (Android 13+) pour afficher les alertes assignées. */
    private fun demanderPermissionNotifications() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            permissionNotifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    /** Déconnexion explicite (bouton du Profil). */
    fun deconnecter() {
        arreterSuiviPosition()
        MqttManager.deconnecter()
        tokenManager.clear()
        startActivity(Intent(this, LoginActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    private fun deconnecterSession() {
        android.widget.Toast.makeText(this, R.string.session_expiree, android.widget.Toast.LENGTH_LONG).show()
        deconnecter()
    }
}

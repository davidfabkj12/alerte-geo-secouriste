package com.lushi.secouriste

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.data.network.MqttManager
import com.lushi.secouriste.data.network.SessionManager
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import com.lushi.secouriste.databinding.ActivityMainBinding
import com.lushi.secouriste.util.DisponibiliteState
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hôte des onglets (Interventions / Profil) + logique transverse : déconnexion sur
 * session expirée (401) et pilotage du [InterventionService] (temps réel MQTT + GPS)
 * selon la disponibilité ([DisponibiliteState], modifiée depuis le Profil).
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var tokenManager: TokenManager
    private lateinit var repository: SecouristeRepository

    private val permissionLocLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        // Permission accordée alors qu'on est en service : relance le service pour activer le GPS.
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true &&
            DisponibiliteState.enService.value == true
        ) {
            InterventionService.demarrer(this)
        }
    }

    private val permissionNotifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* refus possible : pas de notif, sans planter */ }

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

        // Le service de premier plan (MQTT + GPS) suit la disponibilité, mémorisée
        // localement pour le prochain lancement hors réseau.
        DisponibiliteState.enService.observe(this) { actif ->
            tokenManager.saveEnService(actif)
            if (actif) demarrerService() else InterventionService.arreter(this)
        }

        // Session expirée / compte suspendu (401) : déconnexion + retour Login.
        SessionManager.expiree.observe(this) { expiree ->
            if (expiree) { SessionManager.consommer(); deconnecterSession() }
        }

        demanderPermissionNotifications()

        if (!DisponibiliteState.initialise) {
            initialiserDisponibilite(
                depuisLogin = savedInstanceState == null &&
                    intent.getBooleanExtra(EXTRA_DEPUIS_LOGIN, false)
            )
        }
    }

    /**
     * Juste après une connexion : se connecter = se rendre disponible. Aux lancements
     * suivants (session déjà ouverte), on reprend l'état réel du serveur au lieu de
     * forcer « en service » : un secouriste qui s'était mis hors service ne doit pas
     * recevoir d'alertes simplement parce qu'il a rouvert l'app. Hors réseau, repli
     * sur la dernière valeur connue.
     */
    private fun initialiserDisponibilite(depuisLogin: Boolean) {
        if (depuisLogin) {
            DisponibiliteState.definir(true)
            lifecycleScope.launch { repository.majDisponibilite("en_service") }
            return
        }
        DisponibiliteState.definir(tokenManager.isEnService())
        lifecycleScope.launch {
            val r = repository.monProfil()
            if (r is AuthResult.Success && r.data.statut != null) {
                // en_intervention compte comme disponible : le GPS doit continuer.
                DisponibiliteState.definir(r.data.statut != "hors_service")
            }
        }
    }

    /** Assure la permission de localisation (partage GPS) puis (re)démarre le service. */
    private fun demarrerService() {
        val accorde = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!accorde) {
            permissionLocLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
        InterventionService.demarrer(this)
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

    /**
     * Déconnexion explicite (bouton du Profil). On se déclare d'abord hors service :
     * sinon le backend continue de proposer des alertes à un compte déconnecté, et
     * chaque proposition bloque l'alerte 45 s avant d'être relancée. Borné à 3 s :
     * hors réseau, on se déconnecte quand même.
     */
    fun deconnecter() {
        lifecycleScope.launch {
            withTimeoutOrNull(3000) { repository.majDisponibilite("hors_service") }
            fermerSession()
        }
    }

    /** Session expirée / compte suspendu : le token n'est plus valide, pas d'appel serveur. */
    private fun deconnecterSession() {
        android.widget.Toast.makeText(this, R.string.session_expiree, android.widget.Toast.LENGTH_LONG).show()
        fermerSession()
    }

    private fun fermerSession() {
        DisponibiliteState.reinitialiser()
        InterventionService.arreter(this)
        MqttManager.deconnecter()
        tokenManager.clear()
        startActivity(Intent(this, LoginActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    companion object {
        /** true quand MainActivity est ouverte juste après une connexion réussie. */
        const val EXTRA_DEPUIS_LOGIN = "depuis_login"
    }
}

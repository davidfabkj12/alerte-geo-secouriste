package com.lushi.secouriste

import com.lushi.secouriste.ui.disparitions.SuiviDisparitions
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.NavHostFragment
import androidx.navigation.ui.setupWithNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
        if (DisponibiliteState.enService.value != true) return@registerForActivityResult
        if (permissions[Manifest.permission.ACCESS_FINE_LOCATION] == true) {
            InterventionService.demarrer(this)
        } else {
            // Sans position, le dispatch ne peut pas proposer d'alertes à ce secouriste
            // (et Android 14+ refuse le service de premier plan) : hors service.
            android.widget.Toast.makeText(this, R.string.localisation_requise, android.widget.Toast.LENGTH_LONG).show()
            DisponibiliteState.imposerHorsService()
            confirmerHorsService()
        }
    }

    private val permissionNotifLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* refus possible : pas de notif, sans planter */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Contenu sous la barre d'état ; la barre de navigation gère elle-même le bas de l'écran.
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { vue, insets ->
            val barres = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            vue.updatePadding(left = barres.left, top = barres.top, right = barres.right)
            insets
        }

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
            if (actif) {
                demarrerService()
                proposerExclusionBatterie()
            } else {
                SuiviDisparitions.reconcilier(this, emptySet())
                InterventionService.arreter(this)
            }
        }

        // Session expirée / compte suspendu (401) : déconnexion + retour Login.
        SessionManager.expiree.observe(this) { expiree ->
            if (expiree) { SessionManager.consommer(); deconnecterSession() }
        }

        demanderPermissionNotifications()
        ouvrirDisparitions(intent)

        if (!DisponibiliteState.initialise) {
            initialiserDisponibilite(
                depuisLogin = savedInstanceState == null &&
                    intent.getBooleanExtra(EXTRA_DEPUIS_LOGIN, false)
            )
        } else if (DisponibiliteState.horsServiceAConfirmer) {
            confirmerHorsService() // l'écran précédent s'est fermé avant la confirmation
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ouvrirDisparitions(intent)
    }

    private fun ouvrirDisparitions(intent: Intent) {
        if (intent.getBooleanExtra(SuiviDisparitions.EXTRA, false)) {
            intent.removeExtra(SuiviDisparitions.EXTRA)
            binding.bottomNav.selectedItemId = R.id.nav_disparitions
        }
    }

    private fun confirmerHorsService() {
        lifecycleScope.launch {
            DisponibiliteState.confirmerHorsService(repository) {
                android.widget.Toast.makeText(
                    this@MainActivity, R.string.hors_service_non_enregistre, android.widget.Toast.LENGTH_LONG
                ).show()
            }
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
            lifecycleScope.launch {
                // Échec : ne pas laisser croire au secouriste qu'il recevra des alertes.
                val erreur = DisponibiliteState.demander(repository, actif = true, actuelle = false)
                if (erreur != null) {
                    android.widget.Toast.makeText(this@MainActivity, erreur, android.widget.Toast.LENGTH_LONG).show()
                }
            }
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

    /**
     * (Re)démarre le service si la localisation est autorisée ; sinon la demande
     * d'abord, le service démarrant dans le retour de la demande. Le démarrer sans
     * la permission faisait planter l'app sur Android 14+.
     */
    private fun demarrerService() {
        if (!InterventionService.demarrer(this)) {
            permissionLocLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    /**
     * Beaucoup de téléphones (Tecno, Infinix, itel, Xiaomi…) arrêtent les applis en
     * arrière-plan pour économiser la batterie, service de premier plan compris : le
     * secouriste ne recevrait plus les alertes. On le guide une fois vers les réglages.
     */
    private fun proposerExclusionBatterie() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (pm.isIgnoringBatteryOptimizations(packageName)) return
        val reglages = getSharedPreferences(PREFS_REGLAGES, MODE_PRIVATE)
        if (reglages.getBoolean(CLE_BATTERIE_PROPOSEE, false)) return
        reglages.edit().putBoolean(CLE_BATTERIE_PROPOSEE, true).apply()

        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.batterie_titre)
            .setMessage(R.string.batterie_message)
            .setNegativeButton(R.string.plus_tard, null)
            .setPositiveButton(R.string.ouvrir_reglages) { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                } catch (e: ActivityNotFoundException) {
                    startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            }
            .show()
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
        SuiviDisparitions.reconcilier(this, emptySet())
        DisponibiliteState.reinitialiser()
        InterventionService.arreter(this)
        // L'écran de connexion et son message remplacent l'avis du service, s'il est déjà affiché.
        NotificationManagerCompat.from(this).cancel(InterventionService.NOTIF_FIN_SESSION_ID)
        MqttManager.deconnecter()
        tokenManager.clear()
        startActivity(Intent(this, LoginActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish()
    }

    companion object {
        /** true quand MainActivity est ouverte juste après une connexion réussie. */
        const val EXTRA_DEPUIS_LOGIN = "depuis_login"

        // Réglages non sensibles, conservés d'un compte à l'autre (pas dans TokenManager).
        private const val PREFS_REGLAGES = "reglages"
        private const val CLE_BATTERIE_PROPOSEE = "batterie_proposee"
    }
}

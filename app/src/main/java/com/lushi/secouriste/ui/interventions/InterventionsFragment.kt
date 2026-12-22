package com.lushi.secouriste.ui.interventions

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.lushi.secouriste.DetailInterventionActivity
import com.lushi.secouriste.InterventionService
import com.lushi.secouriste.R
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.data.network.MqttManager
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import com.lushi.secouriste.databinding.FragmentInterventionsBinding
import com.lushi.secouriste.ui.InterventionAdapter
import com.lushi.secouriste.util.DisponibiliteState
import com.lushi.secouriste.util.StatutUi
import com.lushi.secouriste.util.BlocageNotifications
import com.lushi.secouriste.util.avertissementPosition
import com.lushi.secouriste.util.suivrePosition
import kotlinx.coroutines.Job
import com.lushi.secouriste.util.blocageNotifications
import com.lushi.secouriste.util.intentDetailsApplication
import com.lushi.secouriste.util.intentReglagesNotifications
import com.lushi.secouriste.util.appeler
import com.lushi.secouriste.util.confirmerAction
import com.lushi.secouriste.util.confirmerStatut
import com.lushi.secouriste.util.signalerStatutEnregistre
import kotlinx.coroutines.launch

class InterventionsFragment : Fragment() {

    private var _binding: FragmentInterventionsBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: SecouristeRepository

    private val adapter = InterventionAdapter(
        onAppeler = { tel -> requireContext().appeler(tel) },
        onStatut = { intervention, statut -> majStatut(intervention, statut) },
        onCloturer = { intervention -> ouvrirDetail(intervention.id, rapport = true) },
        onOuvrir = { intervention -> ouvrirDetail(intervention.id) }
    )

    // Alerte entrante (reçue par MQTT, pas encore prise en charge).
    private var nouvelleAlerteId: String? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentInterventionsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tokenManager = TokenManager(requireContext())
        repository = SecouristeRepository(
            ApiClient.retrofit.create(ApiService::class.java), tokenManager
        )

        binding.tvNom.text = tokenManager.getUserName()

        binding.rvInterventions.layoutManager = LinearLayoutManager(requireContext())
        binding.rvInterventions.adapter = adapter

        binding.btnPrendreEnCharge.setOnClickListener {
            val id = nouvelleAlerteId ?: return@setOnClickListener
            requireContext().confirmerStatut("en_cours") { accepter(id) }
        }
        binding.btnDecliner.setOnClickListener {
            val id = nouvelleAlerteId ?: return@setOnClickListener
            requireContext().confirmerAction(
                "Décliner l'alerte",
                "Décliner cette alerte ? Elle sera proposée au secouriste disponible suivant.",
                "Décliner"
            ) { decliner(id) }
        }
        // Voir la nouvelle alerte sur la carte avant de décider.
        binding.cardNouvelle.setOnClickListener {
            nouvelleAlerteId?.let { ouvrirDetail(it) }
        }

        setupObservers()
    }

    /** Accepte la proposition (audit), puis démarre l'intervention (statut en_cours). */
    private fun accepter(alerteId: String) {
        lifecycleScope.launch {
            when (val r = repository.repondre(alerteId, "accepter")) {
                is AuthResult.Success -> {
                    if (nouvelleAlerteId == alerteId) masquerCarteNouvelle()
                    majStatutParId(alerteId, "en_cours")
                }
                is AuthResult.Error -> {
                    _binding ?: return@launch
                    Toast.makeText(requireContext(), r.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun decliner(alerteId: String) {
        lifecycleScope.launch {
            when (val r = repository.repondre(alerteId, "decliner")) {
                is AuthResult.Success -> {
                    _binding ?: return@launch
                    Toast.makeText(requireContext(), R.string.alerte_declinee, Toast.LENGTH_SHORT).show()
                    masquerCarteNouvelle()
                    charger()
                }
                is AuthResult.Error -> {
                    _binding ?: return@launch
                    Toast.makeText(requireContext(), r.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun masquerCarteNouvelle() {
        _binding ?: return
        suiviAge?.cancel()
        binding.cardNouvelle.visibility = View.GONE
        nouvelleAlerteId = null
    }

    /**
     * Mention affichée quand la proposition n'est pas neuve : d'autres secouristes
     * ont été sollicités avant (ils ont décliné, ou leur proposition a expiré).
     */
    private fun libelleRefus(refus: Int?): String = when {
        refus == null || refus <= 0 -> ""
        refus == 1 -> "\nDéjà proposée à 1 autre secouriste avant vous"
        else -> "\nDéjà proposée à $refus autres secouristes avant vous"
    }

    private var suiviAge: Job? = null

    private fun afficherProposition(resume: String, precisionM: Double?, positionAt: String?) {
        suiviAge?.cancel()
        suiviAge = viewLifecycleOwner.suivrePosition(precisionM, positionAt) { qualite ->
            val conseil = requireContext().avertissementPosition(qualite, R.string.position_conseil_proposition)
            binding.tvNouvelleDetail.text = if (conseil == null) resume else "$resume\n$conseil"
        }
        binding.cardNouvelle.visibility = View.VISIBLE
    }

    override fun onResume() {
        super.onResume()
        charger() // rafraîchit au retour du détail / changement d'onglet
        majAvertissementNotifications() // aussi au retour des réglages ou de la demande de permission
    }

    /** Sans notifications, une alerte proposée en arrière-plan passerait inaperçue. */
    private fun majAvertissementNotifications() {
        val blocage = requireContext().blocageNotifications()
        binding.cardNotifications.visibility =
            if (blocage == BlocageNotifications.AUCUN) View.GONE else View.VISIBLE
        binding.btnActiverNotifications.setOnClickListener {
            val contexte = requireContext()
            try {
                startActivity(contexte.intentReglagesNotifications(blocage))
            } catch (_: ActivityNotFoundException) {
                startActivity(contexte.intentDetailsApplication())
            }
        }
    }

    private fun setupObservers() {
        var deconnecte = false
        MqttManager.connecte.observe(viewLifecycleOwner) { connecte ->
            // Après une coupure, relire les affectations sans renvoyer de décision.
            if (connecte && deconnecte) charger()
            deconnecte = !connecte
            val couleur = if (connecte) R.color.mqtt_connected else R.color.mqtt_disconnected
            binding.mqttIndicator.setBackgroundColor(ContextCompat.getColor(requireContext(), couleur))
            binding.tvMqtt.text =
                getString(if (connecte) R.string.mqtt_connecte else R.string.mqtt_deconnecte)
        }

        MqttManager.notification.observe(viewLifecycleOwner) { notif ->
            if (notif == null) return@observe
            when {
                notif.type == "nouvelle_alerte" -> {
                    // Affichage optimiste immédiat depuis le payload MQTT ; charger()
                    // ci-dessous reconcilie via mes-propositions (source de vérité).
                    nouvelleAlerteId = notif.alerte_id
                    val type = StatutUi.libelleType(notif.type_incident ?: "autre")
                    val dist = notif.distance_m?.let { " à $it m" } ?: ""
                    afficherProposition(
                        "$type$dist${libelleRefus(notif.refus_precedents)}",
                        notif.precision_m, notif.position_at
                    )
                    charger()
                }
                notif.type == "proposition_expiree" -> {
                    // La proposition est restée sans réponse au-delà du délai : le
                    // backend l'a relancée vers un autre secouriste, elle n'est plus valable ici.
                    if (nouvelleAlerteId == notif.alerte_id) masquerCarteNouvelle()
                    Toast.makeText(requireContext(), "Proposition expirée : l'alerte a été relancée vers un autre secouriste.", Toast.LENGTH_LONG).show()
                    charger()
                }
                notif.type == "alerte_liee" -> {
                    // Alerte du même événement rattachée à l'intervention déjà en cours :
                    // rien à décider, juste informer.
                    Toast.makeText(requireContext(), "Une alerte liée a été ajoutée à votre intervention en cours.", Toast.LENGTH_LONG).show()
                    charger()
                }
                notif.statut == "annulee" -> {
                    Toast.makeText(requireContext(), "Une alerte a été annulée par le citoyen.", Toast.LENGTH_LONG).show()
                    charger()
                }
            }
            MqttManager.consommerNotification()
        }
    }

    private fun ouvrirDetail(id: String, rapport: Boolean = false) {
        startActivity(Intent(requireContext(), DetailInterventionActivity::class.java)
            .putExtra(DetailInterventionActivity.EXTRA_ALERTE_ID, id)
            .putExtra(DetailInterventionActivity.EXTRA_OUVRIR_RAPPORT, rapport))
    }

    private fun charger() {
        binding.progress.visibility = View.VISIBLE
        binding.tvVide.visibility = View.GONE
        lifecycleScope.launch {
            when (val r = repository.mesInterventions()) {
                is AuthResult.Success -> {
                    _binding ?: return@launch
                    binding.progress.visibility = View.GONE
                    adapter.soumettre(r.data)
                    // GPS précis seulement pendant une intervention (batterie, data).
                    InterventionService.signalerIntervention(
                        requireContext(), r.data.isNotEmpty(), DisponibiliteState.enService.value == true
                    )
                    binding.tvVide.visibility = if (r.data.isEmpty()) View.VISIBLE else View.GONE
                }
                is AuthResult.Error -> {
                    _binding ?: return@launch
                    binding.progress.visibility = View.GONE
                    Toast.makeText(requireContext(), r.message, Toast.LENGTH_SHORT).show()
                }
            }
            rafraichirProposition()
        }
    }

    /**
     * Source de vérité de la bannière « nouvelle alerte » : avant d'être acceptée,
     * une alerte proposée n'apparaît PAS dans mes-alertes (secouriste_id pas encore
     * posé) — seule mes-propositions permet de la (re)trouver, y compris après un
     * redémarrage de l'app ou une notification MQTT manquée.
     */
    private suspend fun rafraichirProposition() {
        when (val r = repository.mesPropositions()) {
            is AuthResult.Success -> {
                _binding ?: return
                val proposition = r.data.firstOrNull()
                if (proposition == null) {
                    masquerCarteNouvelle()
                } else {
                    nouvelleAlerteId = proposition.alerte_id
                    val type = StatutUi.libelleType(proposition.type_incident)
                    val dist = proposition.distance_metres?.let { " à $it m" } ?: ""
                    afficherProposition(
                        "$type$dist${libelleRefus(proposition.refus_precedents)}",
                        proposition.precision_m, proposition.position_at
                    )
                }
            }
            is AuthResult.Error -> { /* silencieux : ne bloque pas l'affichage des interventions actives */ }
        }
    }

    private fun majStatut(intervention: Intervention, statut: String) {
        requireContext().confirmerStatut(statut, attribuee = true) {
            majStatutParId(intervention.id, statut)
        }
    }

    private fun majStatutParId(id: String, statut: String) {
        lifecycleScope.launch {
            when (val r = repository.majStatut(id, statut)) {
                is AuthResult.Success -> {
                    _binding ?: return@launch
                    requireContext().signalerStatutEnregistre(statut)
                    charger()
                }
                is AuthResult.Error -> {
                    // Fragment détaché pendant l'appel : requireContext() planterait.
                    _binding ?: return@launch
                    Toast.makeText(requireContext(), r.message, Toast.LENGTH_SHORT).show()
                    if (statut == "en_cours") charger()
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

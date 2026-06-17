package com.lushi.secouriste.ui.interventions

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
import com.lushi.secouriste.util.StatutUi
import com.lushi.secouriste.util.appeler
import com.lushi.secouriste.util.confirmerAction
import kotlinx.coroutines.launch

class InterventionsFragment : Fragment() {

    private var _binding: FragmentInterventionsBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: SecouristeRepository

    private val adapter = InterventionAdapter(
        onAppeler = { tel -> requireContext().appeler(tel) },
        onStatut = { intervention, statut -> majStatut(intervention, statut) },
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
            val (titre, message, bouton) = StatutUi.confirmation("en_cours")
            requireContext().confirmerAction(titre, message, bouton) {
                majStatutParId(id, "en_cours") {
                    binding.cardNouvelle.visibility = View.GONE
                    nouvelleAlerteId = null
                }
            }
        }
        // Voir la nouvelle alerte sur la carte avant de décider.
        binding.cardNouvelle.setOnClickListener {
            nouvelleAlerteId?.let { ouvrirDetail(it) }
        }

        setupObservers()
    }

    override fun onResume() {
        super.onResume()
        charger() // rafraîchit au retour du détail / changement d'onglet
    }

    private fun setupObservers() {
        MqttManager.connecte.observe(viewLifecycleOwner) { connecte ->
            val couleur = if (connecte) R.color.mqtt_connected else R.color.mqtt_disconnected
            binding.mqttIndicator.setBackgroundColor(ContextCompat.getColor(requireContext(), couleur))
            binding.tvMqtt.text =
                getString(if (connecte) R.string.mqtt_connecte else R.string.mqtt_deconnecte)
        }

        MqttManager.notification.observe(viewLifecycleOwner) { notif ->
            if (notif == null) return@observe
            when {
                notif.type == "nouvelle_alerte" -> {
                    nouvelleAlerteId = notif.alerte_id
                    val type = StatutUi.libelleType(notif.type_incident ?: "autre")
                    val dist = notif.distance_m?.let { " a $it m" } ?: ""
                    binding.tvNouvelleDetail.text = "$type$dist"
                    binding.cardNouvelle.visibility = View.VISIBLE
                    charger() // l'alerte est désormais assignée : elle apparaît aussi dans la liste
                }
                notif.statut == "annulee" -> {
                    Toast.makeText(requireContext(), "Une alerte a été annulée par le citoyen.", Toast.LENGTH_LONG).show()
                    charger()
                }
            }
            MqttManager.consommerNotification()
        }
    }

    private fun ouvrirDetail(id: String) {
        startActivity(Intent(requireContext(), DetailInterventionActivity::class.java)
            .putExtra(DetailInterventionActivity.EXTRA_ALERTE_ID, id))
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
                    binding.tvVide.visibility = if (r.data.isEmpty()) View.VISIBLE else View.GONE
                    // La bannière ne doit rester que tant que l'alerte est encore EN ATTENTE.
                    // Dès qu'elle est prise en charge (statut avancé), clôturée ou annulée
                    // (absente de la liste active), on la retire — sinon elle restait collée
                    // après une clôture faite depuis le détail / la notification.
                    val encoreEnAttente = r.data.any { it.id == nouvelleAlerteId && it.statut == "en_attente" }
                    if (nouvelleAlerteId != null && !encoreEnAttente) {
                        binding.cardNouvelle.visibility = View.GONE
                        nouvelleAlerteId = null
                    }
                }
                is AuthResult.Error -> {
                    _binding ?: return@launch
                    binding.progress.visibility = View.GONE
                    Toast.makeText(requireContext(), r.message, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun majStatut(intervention: Intervention, statut: String) {
        val (titre, message, bouton) = StatutUi.confirmation(statut)
        requireContext().confirmerAction(titre, message, bouton) {
            majStatutParId(intervention.id, statut) { charger() }
        }
    }

    private fun majStatutParId(id: String, statut: String, onSucces: () -> Unit) {
        lifecycleScope.launch {
            when (val r = repository.majStatut(id, statut)) {
                is AuthResult.Success -> { onSucces(); charger() }
                is AuthResult.Error -> Toast.makeText(requireContext(), r.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

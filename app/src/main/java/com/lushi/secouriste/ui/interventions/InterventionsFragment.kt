package com.lushi.secouriste.ui.interventions

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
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
import com.lushi.secouriste.util.QualitePosition
import com.lushi.secouriste.util.StatutUi
import com.lushi.secouriste.util.BlocageNotifications
import com.lushi.secouriste.util.avertissementPosition
import com.lushi.secouriste.util.suivrePosition
import com.lushi.secouriste.util.blocageNotifications
import com.lushi.secouriste.util.intentDetailsApplication
import com.lushi.secouriste.util.intentReglagesNotifications
import com.lushi.secouriste.util.appeler
import com.lushi.secouriste.util.confirmationArretSuivi
import com.lushi.secouriste.util.confirmerAction
import com.lushi.secouriste.util.confirmerStatut
import com.lushi.secouriste.util.signalerStatutEnregistre
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

        // Disponibilité : reflète l'état partagé (qui peut changer après coup, quand
        // MainActivity a lu l'état serveur) et pilote le suivi GPS via MainActivity.
        // Sans état restauré par Android : il relancerait une demande au retour sur l'onglet.
        binding.switchDispo.isSaveEnabled = false
        binding.switchDispo.isChecked = DisponibiliteState.enService.value ?: false
        DisponibiliteState.enService.observe(viewLifecycleOwner) { actif ->
            binding.tvAideDispo.setText(if (actif) R.string.disponible_aide else R.string.hors_service_aide)
            binding.tvService.setText(if (actif) R.string.en_service else R.string.hors_service)
            if (binding.switchDispo.isChecked != actif) binding.switchDispo.isChecked = actif
            majInjoignable()
        }
        binding.switchDispo.setOnCheckedChangeListener { _, checked ->
            // Changement venu de l'état partagé (observer ci-dessus) : rien à envoyer.
            if (checked == DisponibiliteState.enService.value) return@setOnCheckedChangeListener
            val accueil = requireActivity() as AppCompatActivity
            if (checked) changerDisponibilite(accueil, true) else demanderHorsService(accueil)
        }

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
        binding.btnVoirCarte.setOnClickListener {
            nouvelleAlerteId?.let { ouvrirDetail(it) }
        }

        setupObservers()
    }

    /** Va au bout même si l'onglet change : le secouriste compte sur l'état demandé. */
    private fun changerDisponibilite(accueil: AppCompatActivity, actif: Boolean) {
        // Un seul changement à la fois, sans quoi deux réponses pourraient se croiser.
        _binding?.switchDispo?.isEnabled = false
        accueil.lifecycleScope.launch {
            val erreur = DisponibiliteState.demander(repository, actif, actuelle = !actif)
            if (erreur != null) Toast.makeText(accueil, erreur, Toast.LENGTH_LONG).show()
            retablirInterrupteur()
        }
    }

    private var verificationHorsService: Job? = null

    private fun demanderHorsService(accueil: AppCompatActivity) {
        // Le suivi reste actif tant que le passage hors service n'est pas confirmé.
        binding.switchDispo.isChecked = true
        // Éviter les doubles demandes sans faire annoncer « désactivé » par TalkBack.
        if (verificationHorsService?.isActive == true) return
        verificationHorsService = accueil.lifecycleScope.launch {
            val confirmation = repository.confirmationArretSuivi {
                _binding?.tvVerificationDispo?.setText(R.string.verification_en_cours)
            }
            _binding?.tvVerificationDispo?.text = null
            if (accueil.isFinishing) return@launch // session expirée pendant la vérification
            if (confirmation == null) {
                changerDisponibilite(accueil, false)
                return@launch
            }
            // Toujours en service tant que le secouriste n'a pas confirmé.
            retablirInterrupteur()
            accueil.confirmerAction(
                accueil.getString(R.string.hors_service_titre),
                accueil.getString(R.string.hors_service_confirmation, accueil.getString(confirmation.message)),
                accueil.getString(R.string.passer_hors_service),
                R.string.rester_en_service
            ) { changerDisponibilite(accueil, false) }
        }
    }

    private fun retablirInterrupteur() {
        val b = _binding ?: return
        b.switchDispo.isEnabled = true
        b.switchDispo.isChecked = DisponibiliteState.enService.value ?: false
    }

    private var attenteConnexion: Job? = null

    /**
     * Le secouriste n'est prévenu que si la coupure le prive des alertes, et si elle dure :
     * la connexion met quelques secondes à s'établir, et se rétablit souvent seule.
     */
    private fun majInjoignable() {
        val injoignable = DisponibiliteState.enService.value == true && MqttManager.connecte.value != true
        if (!injoignable) {
            attenteConnexion?.cancel()
            attenteConnexion = null
            afficherInjoignable(false)
        } else if (attenteConnexion == null) {
            attenteConnexion = viewLifecycleOwner.lifecycleScope.launch {
                delay(DELAI_INJOIGNABLE_MS)
                afficherInjoignable(true)
            }
        }
    }

    /** L'avertissement remplace l'aide, qui annonce au contraire que les alertes arrivent. */
    private fun afficherInjoignable(injoignable: Boolean) {
        binding.tvInjoignable.visibility = if (injoignable) View.VISIBLE else View.GONE
        binding.tvAideDispo.visibility = if (injoignable) View.GONE else View.VISIBLE
    }

    // Interventions en cours ; null tant que le serveur n'a pas répondu.
    private var nombreEnCours: Int? = null

    /** « Aucune intervention » serait trompeur sous une alerte qui attend une réponse. */
    private fun majVide() {
        val vide = nombreEnCours == 0 && nouvelleAlerteId == null
        binding.tvVide.visibility = if (vide) View.VISIBLE else View.GONE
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
        majVide()
    }

    /**
     * Mention affichée quand la proposition n'est pas neuve : d'autres secouristes
     * ont été sollicités avant (ils ont décliné, ou leur proposition a expiré).
     */
    private fun libelleRefus(refus: Int?): String? = when {
        refus == null || refus <= 0 -> null
        refus == 1 -> "Déjà proposée à 1 autre secouriste avant vous"
        else -> "Déjà proposée à $refus autres secouristes avant vous"
    }

    private var suiviAge: Job? = null

    private fun afficherProposition(
        type: String, distanceM: Int?, refus: Int?, precisionM: Double?, positionAt: String?
    ) {
        binding.ivNouvelleType.setImageResource(StatutUi.iconeType(type))
        binding.tvNouvelleResume.text =
            StatutUi.libelleType(type) + (distanceM?.let { " à ${QualitePosition.distanceLisible(it)}" } ?: "")
        suiviAge?.cancel()
        suiviAge = viewLifecycleOwner.suivrePosition(precisionM, positionAt) { qualite ->
            val conseil = requireContext().avertissementPosition(qualite, R.string.position_conseil_proposition)
            val details = listOfNotNull(libelleRefus(refus), conseil)
            binding.tvNouvelleDetail.text = details.joinToString("\n")
            binding.tvNouvelleDetail.visibility = if (details.isEmpty()) View.GONE else View.VISIBLE
        }
        binding.cardNouvelle.visibility = View.VISIBLE
        majVide()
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
            majInjoignable()
        }

        MqttManager.notification.observe(viewLifecycleOwner) { notif ->
            if (notif == null) return@observe
            when {
                notif.type == "nouvelle_alerte" -> {
                    // Affichage optimiste immédiat depuis le payload MQTT ; charger()
                    // ci-dessous reconcilie via mes-propositions (source de vérité).
                    nouvelleAlerteId = notif.alerte_id
                    afficherProposition(
                        notif.type_incident ?: "autre", notif.distance_m, notif.refus_precedents,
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
        lifecycleScope.launch {
            when (val r = repository.mesInterventions()) {
                is AuthResult.Success -> {
                    _binding ?: return@launch
                    binding.progress.visibility = View.INVISIBLE
                    adapter.soumettre(r.data)
                    // GPS précis seulement pendant une intervention (batterie, data).
                    InterventionService.signalerIntervention(
                        requireContext(), r.data.isNotEmpty(), DisponibiliteState.enService.value == true
                    )
                    nombreEnCours = r.data.size
                    majVide()
                }
                is AuthResult.Error -> {
                    _binding ?: return@launch
                    binding.progress.visibility = View.INVISIBLE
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
                    afficherProposition(
                        proposition.type_incident, proposition.distance_metres, proposition.refus_precedents,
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
        attenteConnexion = null // annulée avec la vue
        nombreEnCours = null
        _binding = null
    }

    private companion object {
        const val DELAI_INJOIGNABLE_MS = 10_000L
    }
}

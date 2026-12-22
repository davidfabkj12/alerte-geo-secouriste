package com.lushi.secouriste.ui.profil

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
import com.lushi.secouriste.MainActivity
import com.lushi.secouriste.R
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.ProfilSecouriste
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import com.lushi.secouriste.databinding.FragmentProfilBinding
import com.lushi.secouriste.util.DisponibiliteState
import com.lushi.secouriste.util.confirmationArretSuivi
import com.lushi.secouriste.util.confirmerAction
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class ProfilFragment : Fragment() {

    private var _binding: FragmentProfilBinding? = null
    private val binding get() = _binding!!

    private lateinit var repository: SecouristeRepository

    private val historiqueAdapter = HistoriqueAdapter(onOuvrir = { intervention ->
        startActivity(Intent(requireContext(), DetailInterventionActivity::class.java)
            .putExtra(DetailInterventionActivity.EXTRA_ALERTE_ID, intervention.id)
            .putExtra(DetailInterventionActivity.EXTRA_LECTURE_SEULE, true))
    })

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        _binding = FragmentProfilBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val tokenManager = TokenManager(requireContext())
        repository = SecouristeRepository(
            ApiClient.retrofit.create(ApiService::class.java), tokenManager
        )

        // Identité immédiate depuis le stockage local (avant l'appel réseau).
        binding.tvNomProfil.text = tokenManager.getUserName()
        binding.tvEmail.text = tokenManager.getEmail()
        binding.tvTelephone.text = tokenManager.getTelephone()

        // Disponibilité : reflète l'état partagé (qui peut changer après coup, quand
        // MainActivity a lu l'état serveur) et pilote le suivi GPS via MainActivity.
        // Sans état restauré par Android : il relancerait une demande au retour sur l'onglet.
        binding.switchDispo.isSaveEnabled = false
        binding.switchDispo.isChecked = DisponibiliteState.enService.value ?: false
        DisponibiliteState.enService.observe(viewLifecycleOwner) { actif ->
            binding.tvAideDispo.setText(if (actif) R.string.disponible_aide else R.string.hors_service_aide)
            if (binding.switchDispo.isChecked != actif) binding.switchDispo.isChecked = actif
        }
        binding.switchDispo.setOnCheckedChangeListener { _, checked ->
            // Changement venu de l'état partagé (observer ci-dessus) : rien à envoyer.
            if (checked == DisponibiliteState.enService.value) return@setOnCheckedChangeListener
            val accueil = requireActivity() as AppCompatActivity
            if (checked) changerDisponibilite(accueil, true) else demanderHorsService(accueil)
        }

        binding.rvHistorique.layoutManager = LinearLayoutManager(requireContext())
        binding.rvHistorique.adapter = historiqueAdapter

        binding.btnDeconnexion.setOnClickListener { demanderDeconnexion() }

        chargerProfil()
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

    /**
     * Un appui pendant la vérification ou la confirmation est ignoré. Le bouton reste
     * actif : le désactiver faisait annoncer « désactivé » puis « activé » par TalkBack.
     */
    private var verificationDeconnexion = false

    private fun demanderDeconnexion() {
        if (verificationDeconnexion) return
        verificationDeconnexion = true
        viewLifecycleOwner.lifecycleScope.launch {
            var fenetreOuverte = false
            try {
                val confirmation = repository.confirmationArretSuivi {
                    binding.tvVerificationDeconnexion.setText(R.string.verification_en_cours)
                }
                _binding ?: return@launch
                val accueil = requireActivity() as MainActivity
                if (accueil.isFinishing) return@launch // session expirée pendant la vérification
                if (confirmation == null) {
                    accueil.deconnecter()
                } else {
                    accueil.confirmerAction(
                        getString(R.string.deconnexion_titre),
                        getString(confirmation.message),
                        getString(R.string.se_deconnecter),
                        R.string.rester_connecte
                    ) { accueil.deconnecter() }
                        .setOnDismissListener { verificationDeconnexion = false }
                    fenetreOuverte = true
                }
            } finally {
                _binding?.tvVerificationDeconnexion?.text = null
                if (!fenetreOuverte) verificationDeconnexion = false
            }
        }
    }

    override fun onResume() {
        super.onResume()
        chargerHistorique() // reflète les interventions récemment clôturées + rapports
    }

    private fun chargerProfil() {
        lifecycleScope.launch {
            when (val r = repository.monProfil()) {
                is AuthResult.Success -> { _binding?.let { afficherProfil(r.data) } }
                is AuthResult.Error -> { /* on garde l'identité locale déjà affichée */ }
            }
        }
    }

    private fun afficherProfil(p: ProfilSecouriste) {
        val nom = listOfNotNull(p.prenom, p.nom).joinToString(" ").trim()
        if (nom.isNotBlank()) binding.tvNomProfil.text = nom
        if (!p.email.isNullOrBlank()) binding.tvEmail.text = p.email
        if (!p.telephone.isNullOrBlank()) binding.tvTelephone.text = p.telephone
        binding.tvOrganisation.text = p.organisation?.takeIf { it.isNotBlank() }
            ?: getString(com.lushi.secouriste.R.string.org_inconnue)
        binding.tvOrgType.text = when (p.organisation_type) {
            "etatique" -> getString(com.lushi.secouriste.R.string.org_etatique)
            "prive"    -> getString(com.lushi.secouriste.R.string.org_privee)
            else       -> ""
        }
    }

    private fun chargerHistorique() {
        lifecycleScope.launch {
            when (val r = repository.monHistorique()) {
                is AuthResult.Success -> {
                    _binding ?: return@launch
                    historiqueAdapter.soumettre(r.data)
                    binding.tvHistoriqueVide.visibility =
                        if (r.data.isEmpty()) View.VISIBLE else View.GONE
                }
                is AuthResult.Error -> { /* silencieux : section historique vide */ }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

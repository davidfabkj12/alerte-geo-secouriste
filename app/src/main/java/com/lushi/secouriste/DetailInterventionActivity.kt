package com.lushi.secouriste

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.View
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.data.network.ApiClient
import com.lushi.secouriste.data.network.ApiService
import com.lushi.secouriste.data.repository.AuthResult
import com.lushi.secouriste.data.repository.SecouristeRepository
import com.lushi.secouriste.databinding.ActivityDetailInterventionBinding
import com.lushi.secouriste.databinding.SheetRapportBinding
import com.lushi.secouriste.util.QualitePosition
import com.lushi.secouriste.util.StatutUi
import com.lushi.secouriste.util.appeler
import com.lushi.secouriste.util.avertissementPosition
import com.lushi.secouriste.util.suivrePosition
import kotlinx.coroutines.Job
import com.lushi.secouriste.util.confirmerAction
import com.lushi.secouriste.util.confirmerStatut
import com.lushi.secouriste.util.signalerStatutEnregistre
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.overlay.Marker
import java.io.File

class DetailInterventionActivity : AppCompatActivity() {
    private var suiviAge: Job? = null

    private lateinit var binding: ActivityDetailInterventionBinding
    private lateinit var repository: SecouristeRepository
    private lateinit var fusedLocationClient: FusedLocationProviderClient

    private var alerteId: String? = null
    private var telephone: String? = null
    private var lectureSeule: Boolean = false

    // Feuille de rapport en cours (clôture)
    private var sheetBinding: SheetRapportBinding? = null
    // Ouvert par « Clôturer » dans la liste : la feuille s'ouvre au premier chargement.
    private var ouvrirRapport = false
    private var pdfUri: Uri? = null

    private val pdfPicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pdfUri = uri
            sheetBinding?.tvPdfNom?.apply {
                text = getString(R.string.pdf_joint) + " : " + nomFichier(uri)
                visibility = View.VISIBLE
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Configuration.getInstance().apply {
            userAgentValue = packageName
            osmdroidBasePath = filesDir
            osmdroidTileCache = cacheDir
        }
        binding = ActivityDetailInterventionBinding.inflate(layoutInflater)
        setContentView(binding.root)

        repository = SecouristeRepository(
            ApiClient.retrofit.create(ApiService::class.java), TokenManager(this)
        )
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)

        alerteId = intent.getStringExtra(EXTRA_ALERTE_ID)
        lectureSeule = intent.getBooleanExtra(EXTRA_LECTURE_SEULE, false)
        // Pas après une recréation (rotation) : la feuille a pu être fermée volontairement.
        ouvrirRapport = savedInstanceState == null && intent.getBooleanExtra(EXTRA_OUVRIR_RAPPORT, false)

        binding.mapView.setTileSource(TileSourceFactory.MAPNIK)
        binding.mapView.setMultiTouchControls(true)
        binding.mapView.controller.setZoom(15.0)

        binding.btnRetour.setOnClickListener { finish() }
        binding.btnAppeler.setOnClickListener { appeler(telephone) }
        binding.btnCloturer.setOnClickListener { ouvrirFeuilleRapport() }
        charger()
    }

    private fun charger() {
        val id = alerteId ?: return finish()
        lifecycleScope.launch {
            when (val r = repository.getAlerte(id)) {
                is AuthResult.Success -> {
                    afficher(r.data)
                    // Seulement si l'intervention est toujours en cours.
                    if (ouvrirRapport && StatutUi.enIntervention(r.data.statut)) ouvrirFeuilleRapport()
                    ouvrirRapport = false
                }
                is AuthResult.Error -> {
                    Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
    }

    private fun afficher(a: Intervention) {
        telephone = a.citoyen_telephone
        binding.tvTitre.text = getString(R.string.detail_titre)

        // Type d'incident : icone + libelle
        binding.tvType.text = StatutUi.libelleType(a.type_incident)
        binding.ivType.setImageResource(StatutUi.iconeType(a.type_incident))
        binding.ivType.imageTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, StatutUi.couleurType(a.type_incident)))
        binding.ivType.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, StatutUi.couleurTypeFond(a.type_incident)))

        // Pastille de statut arrondie
        binding.tvStatut.text = StatutUi.libelleStatut(a.statut, a.attribuee)
        binding.tvStatut.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, StatutUi.couleurStatutFond(a.statut)))
        binding.tvStatut.setTextColor(ContextCompat.getColor(this, StatutUi.couleurStatut(a.statut)))

        val nom = listOfNotNull(a.citoyen_prenom, a.citoyen_nom).joinToString(" ").ifBlank { "Citoyen" }
        binding.tvCitoyen.text = nom
        binding.tvTelephone.text = a.citoyen_telephone
        binding.tvTelephone.visibility = if (a.citoyen_telephone.isNullOrBlank()) View.GONE else View.VISIBLE
        suiviAge?.cancel()
        // Une intervention passée n'appelle plus aucune action : ni appel, ni recherche.
        if (!lectureSeule) suiviAge = suivrePosition(a.precision_m, a.position_at) { qualite ->
            val texte = avertissementPosition(qualite, R.string.position_conseil_detail)
            binding.tvAvertissementPosition.visibility = if (texte != null) View.VISIBLE else View.GONE
            binding.tvAvertissementPosition.text = texte
        }

        if (!a.description.isNullOrBlank()) {
            binding.tvDescription.visibility = View.VISIBLE
            binding.tvDescription.text = a.description
        } else binding.tvDescription.visibility = View.GONE

        // Carte : marqueur incident
        val pointCitoyen = GeoPoint(a.latitude, a.longitude)
        binding.mapView.overlays.clear()
        binding.mapView.overlays.add(marqueur(pointCitoyen, nom, R.drawable.ic_marker_incident))
        binding.mapView.controller.setCenter(pointCitoyen)

        binding.btnItineraire.setOnClickListener { ouvrirItineraire(a.latitude, a.longitude) }

        if (lectureSeule) {
            afficherLectureSeule(a)
        } else {
            afficherActions(a)
            ajouterPositionSecouriste(pointCitoyen)
        }
        binding.chargement.visibility = View.GONE
        binding.panneauIntervention.visibility = View.VISIBLE
        binding.mapView.invalidate()
    }

    // ── Mode intervention active : actions + position du secouriste ────────────

    private fun afficherActions(a: Intervention) {
        binding.cardRapport.visibility = View.GONE

        val proposition = a.statut == "en_attente" && !a.attribuee
        val principal = StatutUi.prochainStatut(a.statut, a.attribuee)
        val aCloturer = StatutUi.aCloturer(a.statut)
        if (aCloturer) {
            binding.btnPrincipal.visibility = View.VISIBLE
            binding.btnPrincipal.setText(R.string.cloturer_intervention)
            binding.btnPrincipal.setOnClickListener { ouvrirFeuilleRapport() }
        } else if (principal != null) {
            binding.btnPrincipal.visibility = View.VISIBLE
            binding.btnPrincipal.text = principal.second
            binding.btnPrincipal.setOnClickListener {
                confirmerStatut(principal.first, a.attribuee) {
                    if (proposition) accepter(a) else changerStatut(principal.first, termine = false)
                }
            }
        } else {
            binding.btnPrincipal.visibility = View.GONE
        }

        val active = StatutUi.enIntervention(a.statut)
        binding.btnCloturer.visibility = if (active && !aCloturer) View.VISIBLE else View.GONE
        binding.btnAnnuler.visibility = if (active || proposition) View.VISIBLE else View.GONE
        if (proposition) {
            binding.btnAnnuler.text = getString(R.string.decliner)
            binding.btnAnnuler.setOnClickListener {
                confirmerAction(
                    "Décliner l'alerte",
                    "Décliner cette alerte ? Elle sera proposée au secouriste disponible suivant.",
                    getString(R.string.decliner)
                ) { decliner() }
            }
        } else if (active) {
            binding.btnAnnuler.text = getString(R.string.annuler)
            binding.btnAnnuler.setOnClickListener {
                confirmerStatut("annulee") { changerStatut("annulee", termine = true) }
            }
        }
    }

    /** Accepte la proposition (audit), puis démarre l'intervention au statut donné. */
    private fun accepter(alerte: Intervention) {
        lifecycleScope.launch {
            when (val r = repository.repondre(alerte.id, "accepter")) {
                is AuthResult.Success -> {
                    // Si le réseau coupe ici, le prochain essai ne fera que démarrer.
                    binding.tvStatut.text = StatutUi.libelleStatut(alerte.statut, attribuee = true)
                    afficherActions(alerte.copy(attribuee = true))
                    changerStatut("en_cours", termine = false)
                }
                is AuthResult.Error -> Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun decliner() {
        val id = alerteId ?: return
        lifecycleScope.launch {
            when (val r = repository.repondre(id, "decliner")) {
                is AuthResult.Success -> {
                    Toast.makeText(this@DetailInterventionActivity, R.string.alerte_declinee, Toast.LENGTH_SHORT).show()
                    finish()
                }
                is AuthResult.Error -> Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun ajouterPositionSecouriste(pointCitoyen: GeoPoint) {
        val accorde = ContextCompat.checkSelfPermission(
            this, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        if (!accorde) return
        try {
            fusedLocationClient.lastLocation.addOnSuccessListener { loc ->
                if (loc == null || isFinishing) return@addOnSuccessListener
                val pointSec = GeoPoint(loc.latitude, loc.longitude)
                binding.mapView.overlays.add(
                    marqueur(pointSec, getString(R.string.role_secouriste), R.drawable.ic_marker_secouriste)
                )
                // Distance à vol d'oiseau
                val resultats = FloatArray(1)
                android.location.Location.distanceBetween(
                    loc.latitude, loc.longitude, pointCitoyen.latitude, pointCitoyen.longitude, resultats
                )
                binding.tvDistance.text = distanceLisible(resultats[0])
                binding.tvDistance.visibility = View.VISIBLE
                // Cadrer sur les deux points
                val bbox = BoundingBox.fromGeoPoints(listOf(pointSec, pointCitoyen))
                binding.mapView.zoomToBoundingBox(bbox.increaseByScale(1.6f), true, 80)
                binding.mapView.invalidate()
            }
        } catch (e: SecurityException) { /* permission révoquée entre-temps */ }
    }

    private fun distanceLisible(metres: Float): String =
        "à ${QualitePosition.distanceLisible(metres.toInt())} du citoyen"

    // ── Mode lecture seule (depuis l'historique) : rapport, pas d'actions ──────

    private fun afficherLectureSeule(a: Intervention) {
        binding.tvDistance.visibility = View.GONE
        binding.btnItineraire.visibility = View.GONE
        binding.btnPrincipal.visibility = View.GONE
        binding.btnCloturer.visibility = View.GONE
        binding.btnAnnuler.visibility = View.GONE
        binding.btnAppeler.visibility = View.GONE

        binding.cardRapport.visibility = View.VISIBLE
        binding.tvRapportTexte.text = a.rapport_texte?.takeIf { it.isNotBlank() }
            ?: getString(R.string.aucun_rapport)
        binding.btnVoirPdf.visibility = if (a.a_rapport_fichier == true) View.VISIBLE else View.GONE
        binding.btnVoirPdf.setOnClickListener { voirPdf() }
    }

    private fun voirPdf() {
        val id = alerteId ?: return
        lifecycleScope.launch {
            when (val r = repository.telechargerRapport(id)) {
                is AuthResult.Success -> ouvrirPdf(r.data)
                is AuthResult.Error -> Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun ouvrirPdf(octets: ByteArray) {
        try {
            val fichier = File(cacheDir, "rapport.pdf").apply { writeBytes(octets) }
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", fichier)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            if (intent.resolveActivity(packageManager) != null) startActivity(intent)
            else Toast.makeText(this, "Aucun lecteur PDF installé.", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Ouverture du PDF impossible.", Toast.LENGTH_SHORT).show()
        }
    }

    // ── Itinéraire (appli GPS externe) ─────────────────────────────────────────

    private fun ouvrirItineraire(lat: Double, lng: Double) {
        // 1) Navigation directe Google Maps (guidage vocal) si installe.
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$lat,$lng"))
                .setPackage("com.google.android.apps.maps"))
            return
        } catch (_: ActivityNotFoundException) { /* Maps absent : on tente le geo: generique */ }
        // 2) geo: -> n'importe quelle appli de carto/navigation (Waze, etc.), via le selecteur.
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:$lat,$lng?q=$lat,$lng(Citoyen)")))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.maps_indisponible, Toast.LENGTH_SHORT).show()
        }
    }

    // ── Clôture avec rapport (bottom sheet) ────────────────────────────────────

    private fun ouvrirFeuilleRapport() {
        val id = alerteId ?: return
        pdfUri = null
        val sheet = BottomSheetDialog(this)
        val sb = SheetRapportBinding.inflate(layoutInflater)
        sheetBinding = sb
        sheet.setContentView(sb.root)

        sb.btnJoindre.setOnClickListener { pdfPicker.launch(arrayOf("application/pdf")) }
        sb.btnCloturerSheet.setOnClickListener {
            val texte = sb.etRapport.text?.toString()?.trim() ?: ""
            sb.progressRapport.visibility = View.VISIBLE
            sb.btnCloturerSheet.isEnabled = false
            soumettreRapportPuisCloturer(id, texte, pdfUri, sheet)
        }
        sheet.setOnDismissListener { sheetBinding = null }
        sheet.show()
    }

    private fun soumettreRapportPuisCloturer(id: String, texte: String, pdf: Uri?, sheet: BottomSheetDialog) {
        lifecycleScope.launch {
            // 1) Envoi du rapport seulement si quelque chose a été saisi/joint.
            val avecRapport = texte.isNotBlank() || pdf != null
            if (avecRapport) {
                val part = pdf?.let { construirePartPdf(it) }
                when (val r = repository.envoyerRapport(id, texte, part)) {
                    is AuthResult.Success -> { /* continue vers la clôture */ }
                    is AuthResult.Error -> {
                        sheet.findViewById<View>(R.id.progress_rapport)?.visibility = View.GONE
                        // Réactiver le bouton : sinon impossible de réessayer sans rouvrir la feuille.
                        sheetBinding?.btnCloturerSheet?.isEnabled = true
                        Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_LONG).show()
                        return@launch
                    }
                }
            }
            // 2) Clôture de l'intervention.
            when (val r = repository.majStatut(id, "cloture")) {
                is AuthResult.Success -> {
                    val message = if (avecRapport) R.string.cloture_avec_rapport else R.string.intervention_cloturee
                    Toast.makeText(this@DetailInterventionActivity, message, Toast.LENGTH_SHORT).show()
                    sheet.dismiss()
                    finish()
                }
                is AuthResult.Error -> {
                    sheet.findViewById<View>(R.id.progress_rapport)?.visibility = View.GONE
                    sheetBinding?.btnCloturerSheet?.isEnabled = true
                    Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun construirePartPdf(uri: Uri): MultipartBody.Part? {
        return try {
            val octets = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            val corps = octets.toRequestBody("application/pdf".toMediaTypeOrNull())
            MultipartBody.Part.createFormData("fichier", nomFichier(uri), corps)
        } catch (e: Exception) { null }
    }

    private fun nomFichier(uri: Uri): String {
        var nom = "rapport.pdf"
        contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) c.getString(idx)?.let { nom = it }
        }
        return nom
    }

    // ── Commun ─────────────────────────────────────────────────────────────────

    private fun marqueur(point: GeoPoint, titre: String, icone: Int): Marker =
        Marker(binding.mapView).apply {
            position = point
            title = titre
            icon = ContextCompat.getDrawable(this@DetailInterventionActivity, icone)
            setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
        }

    private fun changerStatut(statut: String, termine: Boolean) {
        val id = alerteId ?: return
        lifecycleScope.launch {
            when (val r = repository.majStatut(id, statut)) {
                is AuthResult.Success -> {
                    signalerStatutEnregistre(statut)
                    if (termine) finish() else charger()
                }
                is AuthResult.Error -> Toast.makeText(this@DetailInterventionActivity, r.message, Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onResume() { super.onResume(); binding.mapView.onResume() }
    override fun onPause() { super.onPause(); binding.mapView.onPause() }

    companion object {
        const val EXTRA_ALERTE_ID = "alerte_id"
        const val EXTRA_LECTURE_SEULE = "lecture_seule"
        const val EXTRA_OUVRIR_RAPPORT = "ouvrir_rapport"
    }
}

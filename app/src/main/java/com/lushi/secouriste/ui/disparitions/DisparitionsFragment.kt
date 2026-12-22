package com.lushi.secouriste.ui.disparitions

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.core.view.ViewCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lushi.secouriste.R
import com.lushi.secouriste.data.network.MqttManager
import com.lushi.secouriste.databinding.FragmentDisparitionsBinding
import com.lushi.secouriste.util.DisponibiliteState
import kotlinx.coroutines.*
import retrofit2.HttpException
import java.text.SimpleDateFormat
import java.util.Locale

class DisparitionsFragment : Fragment(R.layout.fragment_disparitions) {
    private var detail: androidx.appcompat.app.AlertDialog? = null
    private var selection: Fiche? = null
    private var chargement: Job? = null
    private val api by lazy { DisparitionsApi.ouvrir(requireContext()) }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val b = FragmentDisparitionsBinding.bind(view)
        b.actualiserDisparitions.setOnClickListener { charger(b) }
        DisponibiliteState.enService.observe(viewLifecycleOwner) { charger(b) }
        SuiviDisparitions.changement.observe(viewLifecycleOwner) { id ->
            if (id == selection?.id) detail?.dismiss()
            charger(b)
        }
        MqttManager.connecte.observe(viewLifecycleOwner) { if (it) charger(b) }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                try {
                    while (isActive) {
                        charger(b)
                        delay(60_000)
                    }
                } finally {
                    chargement?.cancel()
                    detail?.dismiss()
                    b.fiches.removeAllViews()
                }
            }
        }
    }

    private fun charger(b: FragmentDisparitionsBinding) {
        chargement?.cancel()
        val actif = DisponibiliteState.enService.value == true
        b.actualiserDisparitions.isEnabled = actif
        if (!actif) {
            detail?.dismiss()
            b.fiches.removeAllViews()
            b.etatDisparitions.setText(R.string.disparitions_hors_service)
            return
        }
        chargement = viewLifecycleOwner.lifecycleScope.launch {
            if (b.fiches.childCount == 0) b.etatDisparitions.setText(R.string.disparitions_recherche)
            try {
                val fiches = api.liste().data
                if (selection != null && selection !in fiches) detail?.dismiss()
                SuiviDisparitions.reconcilier(requireContext(), fiches.map { it.id }.toSet())
                b.etatDisparitions.text = if (fiches.isEmpty()) getString(R.string.disparitions_aucune)
                    else getString(R.string.disparitions_en_cours, fiches.size)
                b.fiches.removeAllViews()
                for (fiche in fiches) {
                    val resume = listOf(fiche.identite(resources), getString(fiche.mention),
                        getString(R.string.disparition_lieu, fiche.ville, fiche.dernier_lieu))
                    b.fiches.action(resume.joinToString("\n")) {
                        examiner(fiche)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                detail?.dismiss()
                b.fiches.removeAllViews()
                if (e is HttpException && e.code() in listOf(401, 403)) {
                    SuiviDisparitions.reconcilier(requireContext(), emptySet())
                    b.etatDisparitions.setText(R.string.disparitions_acces_refuse)
                } else b.etatDisparitions.setText(R.string.disparitions_chargement_impossible)
            }
        }
    }

    private fun examiner(fiche: Fiche) {
        if (detail != null || DisponibiliteState.enService.value != true) return
        selection = fiche
        val ctx = requireContext()
        val contenu = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            val marge = (20 * resources.displayMetrics.density).toInt()
            setPadding(marge, marge, marge, marge)
        }
        val etat = contenu.ligne(getString(R.string.disparition_verification))
        etat.accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        val fenetre = MaterialAlertDialogBuilder(ctx)
            .setView(ScrollView(ctx).apply { addView(contenu) })
            .setPositiveButton(R.string.fermer, null).show()
        detail = fenetre
        val job = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val f = api.fiche(fiche.id).data
                selection = f
                etat.setText(f.mention)
                contenu.ligne(f.identite(resources), true)
                contenu.ligne(getString(R.string.disparition_lieu, f.ville, f.dernier_lieu))
                val date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSX", Locale.US).parse(f.disparition_at)
                contenu.ligne(getString(R.string.disparition_date,
                    SimpleDateFormat(getString(R.string.disparition_format_date), Locale.getDefault()).format(date!!)))
                contenu.ligne(f.signalement)
                val portrait = ImageView(ctx).apply {
                    contentDescription = getString(R.string.disparition_portrait, f.prenom)
                    adjustViewBounds = true
                }
                contenu.addView(portrait, -1, (210 * resources.displayMetrics.density).toInt())
                contenu.ligne(getString(R.string.disparition_mise_en_garde))
                for ((nom, numero) in f.contacts()) {
                    contenu.action(getString(R.string.disparition_appeler, getString(nom), numero)) {
                        val appel = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", numero, null))
                        try { startActivity(appel) } catch (_: android.content.ActivityNotFoundException) {
                            Toast.makeText(ctx, R.string.telephone_indisponible, Toast.LENGTH_LONG).show()
                        }
                    }
                }
                val image = withContext(Dispatchers.IO) {
                    api.photo(f.id).use { BitmapFactory.decodeStream(it.byteStream()) }
                }
                if (image != null) portrait.setImageBitmap(image)
                else portrait.contentDescription = getString(R.string.disparition_portrait_indisponible)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                contenu.removeAllViews()
                contenu.ligne(getString(R.string.disparition_fiche_indisponible))
            }
        }
        fenetre.setOnDismissListener {
            job.cancel()
            detail = null
            selection = null
        }
    }

    private fun LinearLayout.ligne(libelle: String, titre: Boolean = false): TextView {
        val vue = TextView(context)
        vue.text = libelle
        vue.textSize = if (titre) 20f else 16f
        vue.setTextColor(context.getColor(R.color.text_primary))
        val marge = (resources.displayMetrics.density * 6).toInt()
        vue.setPadding(0, marge, 0, marge)
        if (titre) {
            vue.setTypeface(null, android.graphics.Typeface.BOLD)
            ViewCompat.setAccessibilityHeading(vue, true)
        }
        addView(vue)
        return vue
    }

    private fun LinearLayout.action(libelle: String, clic: () -> Unit) {
        val bouton = MaterialButton(context, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        bouton.text = libelle
        bouton.setTextColor(context.getColor(R.color.primary_dark))
        bouton.cornerRadius = (14 * resources.displayMetrics.density).toInt()
        bouton.minimumHeight = (56 * resources.displayMetrics.density).toInt()
        bouton.setOnClickListener { clic() }
        addView(bouton, -1, -2)
    }
}

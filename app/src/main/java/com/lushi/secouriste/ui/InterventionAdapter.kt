package com.lushi.secouriste.ui

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.lushi.secouriste.R
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.databinding.ItemInterventionBinding
import com.lushi.secouriste.util.StatutUi

class InterventionAdapter(
    private val onAppeler: (String?) -> Unit,
    private val onStatut: (Intervention, String) -> Unit,
    private val onCloturer: (Intervention) -> Unit,
    private val onOuvrir: (Intervention) -> Unit
) : RecyclerView.Adapter<InterventionAdapter.VH>() {

    private val items = mutableListOf<Intervention>()

    fun soumettre(liste: List<Intervention>) {
        items.clear()
        items.addAll(liste)
        notifyDataSetChanged()
    }

    inner class VH(val b: ItemInterventionBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemInterventionBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val b = holder.b
        val ctx = b.root.context

        b.tvType.text = StatutUi.libelleType(item.type_incident)

        // Icone du type dans un cercle colore
        b.ivType.setImageResource(StatutUi.iconeType(item.type_incident))
        b.ivType.imageTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, StatutUi.couleurType(item.type_incident)))
        b.ivType.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, StatutUi.couleurTypeFond(item.type_incident)))

        // Pastille de statut arrondie (fond clair + texte de la couleur forte)
        b.tvStatut.text = StatutUi.libelleStatut(item.statut, attribuee = true)
        b.tvStatut.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, StatutUi.couleurStatutFond(item.statut)))
        b.tvStatut.setTextColor(ContextCompat.getColor(ctx, StatutUi.couleurStatut(item.statut)))

        val nom = listOfNotNull(item.citoyen_prenom, item.citoyen_nom).joinToString(" ").ifBlank { "Citoyen" }
        b.tvCitoyen.text = listOfNotNull(nom, item.citoyen_telephone).joinToString("  ·  ")

        if (!item.description.isNullOrBlank()) {
            b.tvDescription.visibility = View.VISIBLE
            b.tvDescription.text = item.description
        } else {
            b.tvDescription.visibility = View.GONE
        }

        b.btnAppeler.setOnClickListener { onAppeler(item.citoyen_telephone) }

        // La clôture passe toujours par la feuille de rapport (facultatif), comme dans le détail.
        val aCloturer = StatutUi.aCloturer(item.statut)
        val prochain = StatutUi.prochainStatut(item.statut, attribuee = true)
        b.btnAvancer.visibility = if (aCloturer || prochain != null) View.VISIBLE else View.GONE
        if (aCloturer) {
            b.btnAvancer.setText(R.string.cloturer_intervention)
            b.btnAvancer.setOnClickListener { onCloturer(item) }
        } else if (prochain != null) {
            b.btnAvancer.text = prochain.second
            b.btnAvancer.setOnClickListener { onStatut(item, prochain.first) }
        }

        b.btnCloturer.visibility =
            if (StatutUi.enIntervention(item.statut) && !aCloturer) View.VISIBLE else View.GONE
        b.btnCloturer.setOnClickListener { onCloturer(item) }
        b.btnAnnuler.setOnClickListener { onStatut(item, "annulee") }
        b.root.setOnClickListener { onOuvrir(item) }
    }
}

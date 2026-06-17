package com.lushi.secouriste.ui.profil

import android.content.res.ColorStateList
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.lushi.secouriste.data.model.Intervention
import com.lushi.secouriste.databinding.ItemHistoriqueBinding
import com.lushi.secouriste.util.StatutUi

class HistoriqueAdapter(
    private val onOuvrir: (Intervention) -> Unit
) : RecyclerView.Adapter<HistoriqueAdapter.VH>() {

    private val items = mutableListOf<Intervention>()

    fun soumettre(liste: List<Intervention>) {
        items.clear()
        items.addAll(liste)
        notifyDataSetChanged()
    }

    inner class VH(val b: ItemHistoriqueBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val b = ItemHistoriqueBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(b)
    }

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = items[position]
        val b = holder.b
        val ctx = b.root.context

        b.tvType.text = StatutUi.libelleType(item.type_incident)
        b.tvDate.text = jour(item.cloture_at ?: item.created_at)

        b.ivType.setImageResource(StatutUi.iconeType(item.type_incident))
        b.ivType.imageTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, StatutUi.couleurType(item.type_incident)))
        b.ivType.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, StatutUi.couleurTypeFond(item.type_incident)))

        b.tvStatut.text = StatutUi.libelleStatut(item.statut)
        b.tvStatut.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(ctx, StatutUi.couleurStatutFond(item.statut)))
        b.tvStatut.setTextColor(ContextCompat.getColor(ctx, StatutUi.couleurStatut(item.statut)))

        val aRapport = item.a_rapport_fichier == true || !item.rapport_texte.isNullOrBlank()
        b.tvRapport.visibility = if (aRapport) View.VISIBLE else View.GONE

        b.root.setOnClickListener { onOuvrir(item) }
    }

    /** Convertit un horodatage ISO (yyyy-MM-dd...) en date courte jj/MM/aaaa. */
    private fun jour(iso: String?): String {
        if (iso == null || iso.length < 10) return ""
        val p = iso.substring(0, 10).split("-")
        return if (p.size == 3) "${p[2]}/${p[1]}/${p[0]}" else iso.substring(0, 10)
    }
}

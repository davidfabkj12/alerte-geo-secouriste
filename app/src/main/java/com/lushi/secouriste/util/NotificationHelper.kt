package com.lushi.secouriste.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.TaskStackBuilder
import androidx.core.content.ContextCompat
import com.lushi.secouriste.DetailInterventionActivity
import com.lushi.secouriste.MainActivity
import com.lushi.secouriste.R
import com.lushi.secouriste.data.model.NotificationSecouriste

/**
 * Notifications systeme du secouriste. Pour l'instant : une alerte vient de lui etre
 * assignee par le systeme (canal haute priorite, heads-up). Le tap ouvre directement
 * l'intervention. Fonctionne aussi app en arriere-plan (tant que le process vit).
 */
object NotificationHelper {

    const val CANAL_ALERTES = "secouriste_alertes"

    private fun creerCanal(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        // Recréer un canal existant ne met à jour que son nom et sa description : les
        // réglages choisis par l'utilisateur (son, importance, blocage) sont conservés.
        val canal = NotificationChannel(
            CANAL_ALERTES,
            context.getString(R.string.canal_alertes_nom),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = context.getString(R.string.canal_alertes_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(canal)
    }

    /** Affiche une notification « nouvelle alerte assignee ». */
    fun notifierNouvelleAlerte(context: Context, notif: NotificationSecouriste) {
        creerCanal(context)

        val type = StatutUi.libelleType(notif.type_incident ?: "autre")
        val dist = notif.distance_m?.let { " à $it m" } ?: ""
        val texte = context.getString(R.string.notif_alerte_texte, "$type$dist")

        // Pile de retour synthetique : MainActivity (liste) sous le detail, pour qu'au
        // retour on revienne sur les interventions (qui se rafraichissent) et non hors de l'app.
        val detailIntent = Intent(context, DetailInterventionActivity::class.java)
            .putExtra(DetailInterventionActivity.EXTRA_ALERTE_ID, notif.alerte_id)
        val pending = TaskStackBuilder.create(context).run {
            addNextIntent(Intent(context, MainActivity::class.java))
            addNextIntent(detailIntent)
            getPendingIntent(
                notif.alerte_id.hashCode(),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        val notification = NotificationCompat.Builder(context, CANAL_ALERTES)
            .setSmallIcon(R.drawable.map_pin)
            .setColor(ContextCompat.getColor(context, R.color.primary))
            .setContentTitle(context.getString(R.string.notif_alerte_titre))
            .setContentText(texte)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()

        // Sans la permission POST_NOTIFICATIONS (Android 13+), notify() est ignore sans planter.
        try {
            NotificationManagerCompat.from(context)
                .notify(notif.alerte_id.hashCode(), notification)
        } catch (_: SecurityException) {
            // Permission refusee : on n'affiche pas, mais l'app reste fonctionnelle.
        }
    }
}

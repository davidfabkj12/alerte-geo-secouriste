package com.lushi.secouriste.ui.disparitions

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.MutableLiveData
import com.lushi.secouriste.MainActivity
import com.lushi.secouriste.R
import com.lushi.secouriste.data.local.TokenManager
import kotlinx.coroutines.*
import retrofit2.HttpException
import java.io.IOException

/** Appelé sur le fil principal, dans la portée du service GPS/MQTT. */
class SuiviDisparitions(
    private val contexte: Context,
    private val scope: CoroutineScope,
    private val session: TokenManager
) {
    private val api by lazy { DisparitionsApi.ouvrir(contexte) }
    private val demandes = mutableMapOf<String, Job>()

    fun recevoir(evenement: EvenementDisparition) {
        val id = evenement.id
        demandes.remove(id)?.cancel()
        if (evenement.retrait) {
            retirer(contexte, id)
            changement.value = id
            return
        }
        val uid = session.getUserId() ?: return
        if (!session.isEnService()) return
        // Un retrait ou un changement de session invalide une lecture en vol.
        val lecture = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val fiche = relire(id)
                ensureActive()
                if (session.getUserId() != uid || !session.isEnService()) return@launch
                changement.value = id
                if (fiche != null) notifier(contexte, fiche) else retirer(contexte, id)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Un échec de synchronisation ne doit pas interrompre le suivi GPS.
                changement.value = id
            } finally {
                if (demandes[id] === coroutineContext[Job]) demandes.remove(id)
            }
        }
        demandes[id] = lecture
        lecture.start()
    }

    private suspend fun relire(id: String): Fiche? {
        repeat(3) { tentative ->
            try {
                return api.fiche(id).data.takeIf {
                    it.id == id && it.statut in listOf("non_verifiee", "validee")
                }
            } catch (e: HttpException) {
                if (e.code() in 400..499) return null
            } catch (_: IOException) {
                // Le transport MQTT peut revenir avant l’API.
            }
            if (tentative < 2) delay(if (tentative == 0) 3000L else 10000L)
        }
        return null
    }

    fun arreter() {
        demandes.values.toList().forEach { it.cancel() }
        demandes.clear()
        reconcilier(contexte, emptySet())
    }

    companion object {
        const val EXTRA = "ouvrir_disparitions"
        private const val CANAL = "disparitions"
        internal const val NUMERO = 7402
        // Sans groupe, Android regroupe d'office les notifications de l'application : toucher ce groupe
        // ouvrait l'accueil et effaçait les fiches. Le résumé de ce groupe ouvre l'onglet Disparitions.
        internal const val GROUPE = "disparitions"
        internal const val RESUME = 7403
        val changement = MutableLiveData<String>()

        internal fun notifier(context: Context, fiche: Fiche) {
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val manager = context.getSystemService(NotificationManager::class.java)
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
                NotificationChannel(CANAL, context.getString(R.string.disparitions), NotificationManager.IMPORTANCE_DEFAULT))
            val avis = NotificationCompat.Builder(context, CANAL)
                .setSmallIcon(R.drawable.ic_disparition)
                .setContentTitle(context.getString(R.string.disparition_notification_titre))
                .setContentText(context.getString(fiche.mention))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setAutoCancel(true).setOnlyAlertOnce(true)
                .setGroup(GROUPE)
                .setContentIntent(ouvrir(context))
                .build()
            manager.notify(fiche.id, NUMERO, avis)
            resumer(context, 1)
        }

        internal fun retirer(context: Context, id: String) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.cancel(id, NUMERO)
            // L'annulation n'est pas encore visible dans activeNotifications : la fiche retirée est exclue.
            resumer(context, manager.activeNotifications.count { it.id == NUMERO && it.tag != id })
        }

        fun reconcilier(context: Context, ids: Set<String>) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val actives = manager.activeNotifications.filter { it.id == NUMERO }
            actives.filter { it.tag !in ids }.forEach { manager.cancel(it.tag, NUMERO) }
            resumer(context, actives.count { it.tag in ids })
        }

        private fun ouvrir(context: Context): PendingIntent = PendingIntent.getActivity(context, NUMERO,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                .putExtra(EXTRA, true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        private fun resumer(context: Context, fiches: Int) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (fiches == 0) {
                manager.cancel(GROUPE, RESUME)
                return
            }
            // Android limite le rythme des mises à jour : un résumé déjà affiché n'est pas republié.
            if (manager.activeNotifications.any { it.id == RESUME && it.tag == GROUPE }) return
            if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                    context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val resume = NotificationCompat.Builder(context, CANAL)
                .setSmallIcon(R.drawable.ic_disparition)
                .setContentTitle(context.getString(R.string.disparition_notification_titre))
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setGroup(GROUPE).setGroupSummary(true)
                .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
                .setAutoCancel(true).setOnlyAlertOnce(true)
                .setContentIntent(ouvrir(context))
                .build()
            manager.notify(GROUPE, RESUME, resume)
        }
    }
}

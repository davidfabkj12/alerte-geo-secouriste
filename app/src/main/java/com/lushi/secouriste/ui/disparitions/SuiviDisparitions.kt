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
    private val manager = contexte.getSystemService(NotificationManager::class.java)

    fun recevoir(evenement: EvenementDisparition) {
        val id = evenement.id
        demandes.remove(id)?.cancel()
        if (evenement.retrait) {
            manager.cancel(id, NUMERO)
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
                if (fiche != null) notifier(fiche) else manager.cancel(id, NUMERO)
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

    private fun notifier(fiche: Fiche) {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                contexte, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel(CANAL, contexte.getString(R.string.disparitions), NotificationManager.IMPORTANCE_DEFAULT))
        val ouvrir = Intent(contexte, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            .putExtra(EXTRA, true)
        val avis = NotificationCompat.Builder(contexte, CANAL)
            .setSmallIcon(R.drawable.ic_disparition)
            .setContentTitle(contexte.getString(R.string.disparition_notification_titre))
            .setContentText(contexte.getString(fiche.mention))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true).setOnlyAlertOnce(true)
            .setContentIntent(PendingIntent.getActivity(contexte, NUMERO, ouvrir,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        manager.notify(fiche.id, NUMERO, avis)
    }

    companion object {
        const val EXTRA = "ouvrir_disparitions"
        private const val CANAL = "disparitions"
        private const val NUMERO = 7402
        val changement = MutableLiveData<String>()

        fun reconcilier(context: Context, ids: Set<String>) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.activeNotifications.filter { it.id == NUMERO && it.tag !in ids }
                .forEach { manager.cancel(it.tag, NUMERO) }
        }
    }
}

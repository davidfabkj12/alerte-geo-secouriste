package com.lushi.secouriste.util

import android.content.Context
import androidx.annotation.StringRes
import com.lushi.secouriste.R
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Recalcule localement le message sans recharger l’intervention ni relancer MQTT. */
fun LifecycleOwner.suivrePosition(
    precisionM: Double?,
    positionAt: String?,
    afficher: (QualitePosition) -> Unit
): Job = lifecycleScope.launch {
    repeatOnLifecycle(Lifecycle.State.STARTED) {
        while (true) {
            val qualite = QualitePosition.evaluer(precisionM, positionAt, System.currentTimeMillis())
            afficher(qualite)
            delay(qualite.prochainCalculMs ?: break)
        }
    }
}

fun Context.avertissementPosition(q: QualitePosition, @StringRes conseil: Int): String? {
    if (!q.douteuse) return null
    val constats = listOfNotNull(
        q.precisionM?.let { getString(R.string.position_approximative, QualitePosition.distanceLisible(it)) },
        if (q.ageInconnu) getString(R.string.position_age_inconnu) else null,
        q.ageMinutes?.let { getString(R.string.position_ancienne, it) }
    )
    return constats.joinToString(" · ") + "\n" + getString(conseil)
}

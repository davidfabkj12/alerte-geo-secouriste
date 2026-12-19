package com.lushi.secouriste.util

import android.content.Context
import androidx.annotation.StringRes
import com.lushi.secouriste.R

/**
 * Texte d'avertissement d'une position douteuse, suivi de [conseil] ; null si la
 * position est précise et récente, ou si l'information manque.
 */
fun Context.avertissementPosition(
    precisionM: Double?,
    positionAt: String?,
    @StringRes conseil: Int
): String? {
    val q = QualitePosition.evaluer(precisionM, positionAt, System.currentTimeMillis())
    if (!q.douteuse) return null
    val constats = listOfNotNull(
        q.precisionM?.let { getString(R.string.position_approximative, QualitePosition.distanceLisible(it)) },
        q.ageMinutes?.let { getString(R.string.position_ancienne, it) }
    )
    return constats.joinToString(" · ") + "\n" + getString(conseil)
}

package com.lushi.secouriste.util

import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/**
 * Qualité de la position envoyée avec le SOS. Le citoyen peut n'avoir partagé
 * qu'une position approximative, ou une position mesurée avant l'alerte : le
 * secouriste doit alors appeler la victime pour la situer.
 *
 * [precisionM] est renseigné si la position est plus imprécise que
 * [SEUIL_PRECISION_M] ; [ageMinutes] si elle date de plus de [SEUIL_AGE_MS].
 * Une heure absente, illisible ou future ne prouve jamais que la position est récente.
 */
data class QualitePosition(
    val precisionM: Int?,
    val ageMinutes: Long?,
    val ageInconnu: Boolean,
    val prochainCalculMs: Long?
) {
    val douteuse: Boolean get() = precisionM != null || ageMinutes != null || ageInconnu

    companion object {
        const val SEUIL_PRECISION_M = 100.0
        const val SEUIL_AGE_MS = 2 * 60 * 1000L

        fun evaluer(precisionM: Double?, positionAt: String?, maintenantMs: Long): QualitePosition {
            val imprecise = precisionM?.takeIf { it > SEUIL_PRECISION_M }?.let { Math.round(it).toInt() }
            val heure = positionAt?.let { instantMs(it) }
            if (heure == null || heure <= 0 || heure > maintenantMs) {
                return QualitePosition(imprecise, null, ageInconnu = true, prochainCalculMs = null)
            }
            val ageMs = maintenantMs - heure
            val ancienne = ageMs > SEUIL_AGE_MS
            return QualitePosition(
                precisionM = imprecise,
                ageMinutes = if (ancienne) ageMs / 60_000 else null,
                ageInconnu = false,
                prochainCalculMs = if (ancienne) 60_000 - ageMs % 60_000 else SEUIL_AGE_MS - ageMs + 1
            )
        }

        /** Heure ISO 8601 du serveur (« 2026-12-19T18:52:00.000Z »), ou null si illisible. */
        fun instantMs(iso: String): Long? {
            for (motif in listOf("yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX")) {
                val format = SimpleDateFormat(motif, Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                    isLenient = false
                }
                val curseur = ParsePosition(0)
                val date = format.parse(iso, curseur)
                if (date != null && curseur.index == iso.length) return date.time
            }
            return null
        }

        /** « 350 m » ou « 1,2 km » (séparateur décimal français). */
        fun distanceLisible(metres: Int): String =
            if (metres < 1000) "$metres m"
            else String.format(Locale.FRENCH, "%.1f km", metres / 1000.0)
    }
}

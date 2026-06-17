package com.lushi.secouriste.util

import android.content.Context
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/**
 * Boîte de dialogue de confirmation pour toute action qui modifie le système
 * (changement de statut, clôture, annulation). « Annuler » par défaut.
 */
fun Context.confirmerAction(
    titre: String,
    message: String,
    texteConfirmer: String,
    onConfirmer: () -> Unit
) {
    MaterialAlertDialogBuilder(this)
        .setTitle(titre)
        .setMessage(message)
        .setNegativeButton("Annuler", null)
        .setPositiveButton(texteConfirmer) { _, _ -> onConfirmer() }
        .show()
}

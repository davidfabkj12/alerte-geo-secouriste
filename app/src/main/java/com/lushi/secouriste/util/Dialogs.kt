package com.lushi.secouriste.util

import android.content.Context
import androidx.appcompat.app.AlertDialog
import androidx.annotation.StringRes
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lushi.secouriste.R

fun Context.confirmerStatut(statut: String, attribuee: Boolean = false, onConfirmer: () -> Unit) {
    val (titre, message, bouton) = StatutUi.confirmation(statut, attribuee)
    val retour = if (statut == "annulee") R.string.garder_intervention else R.string.annuler
    confirmerAction(titre, message, bouton, retour, onConfirmer)
}

fun Context.confirmerAction(
    titre: String,
    message: String,
    texteConfirmer: String,
    @StringRes texteRetour: Int = R.string.annuler,
    onConfirmer: () -> Unit
): AlertDialog =
    MaterialAlertDialogBuilder(this)
        .setTitle(titre)
        .setMessage(message)
        .setNegativeButton(texteRetour, null)
        .setPositiveButton(texteConfirmer) { _, _ -> onConfirmer() }
        .show()

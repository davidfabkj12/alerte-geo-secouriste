package com.lushi.secouriste.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

/** Ouvre le composeur téléphonique (ACTION_DIAL, aucune permission requise). */
fun Context.appeler(numero: String?) {
    if (numero.isNullOrBlank()) {
        Toast.makeText(this, "Numéro indisponible", Toast.LENGTH_SHORT).show()
        return
    }
    val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$numero"))
    if (intent.resolveActivity(packageManager) != null) startActivity(intent)
    else Toast.makeText(this, "Numéro indisponible", Toast.LENGTH_SHORT).show()
}

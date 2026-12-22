package com.lushi.secouriste

import android.os.Build
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.view.ContextThemeWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.textfield.TextInputLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * TalkBack 17 ne lit plus le libellé d'un champ rempli : chaque champ des formulaires doit le
 * porter dans sa description d'accessibilité dès qu'il contient du texte, et seulement alors.
 */
@RunWith(AndroidJUnit4::class)
class LibellesChampsTest {

    private val formulaires = listOf(R.layout.activity_login, R.layout.sheet_rapport)

    @Test
    fun unChampRempliGardeSonLibelle() {
        assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val contexte = ContextThemeWrapper(instrumentation.targetContext, R.style.Theme_Secouriste)
        var champs = 0
        instrumentation.runOnMainSync {
            for (formulaire in formulaires) {
                for (zone in zones(LayoutInflater.from(contexte).inflate(formulaire, null))) {
                    val champ = zone.editText!!
                    val nom = contexte.resources.getResourceEntryName(champ.id)
                    val libelle = zone.hint?.toString().orEmpty()
                    assertFalse("$nom sans libellé", libelle.isEmpty())
                    assertNull("$nom vide", champ.createAccessibilityNodeInfo().tooltipText)
                    champ.setText("12")
                    assertEquals("$nom rempli", libelle, champ.createAccessibilityNodeInfo().tooltipText?.toString())
                    champs++
                }
            }
        }
        assertEquals(3, champs)
    }

    private fun zones(vue: View): List<TextInputLayout> = when (vue) {
        is TextInputLayout -> listOf(vue)
        is ViewGroup -> (0 until vue.childCount).flatMap { zones(vue.getChildAt(it)) }
        else -> emptyList()
    }
}

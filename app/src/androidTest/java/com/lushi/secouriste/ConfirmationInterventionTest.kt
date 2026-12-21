package com.lushi.secouriste

import android.view.inspector.WindowInspector
import android.widget.Button
import androidx.test.core.app.ActivityScenario
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.lushi.secouriste.util.confirmerStatut
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@SdkSuppress(minSdkVersion = 29)
class ConfirmationInterventionTest {
    @Test
    fun garderEtAnnulerSontDeuxChoixDistincts() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var annulations = 0
        ActivityScenario.launch(LoginActivity::class.java).use { scenario ->
            for (confirmer in listOf(false, true)) {
                scenario.onActivity { activity ->
                    activity.confirmerStatut("annulee") { annulations++ }
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    val dialogue = WindowInspector.getGlobalWindowViews().single {
                        it.findViewById<Button>(android.R.id.button1) != null
                    }
                    val garder = dialogue.findViewById<Button>(android.R.id.button2)
                    val annuler = dialogue.findViewById<Button>(android.R.id.button1)
                    assertEquals("Garder l'intervention", garder.text.toString())
                    assertEquals("Annuler l'intervention", annuler.text.toString())
                    assertTrue(garder.isShown && annuler.isShown)
                    assertTrue((if (confirmer) annuler else garder).performClick())
                }
                instrumentation.waitForIdleSync()
                assertEquals(if (confirmer) 1 else 0, annulations)
            }
        }
    }
}

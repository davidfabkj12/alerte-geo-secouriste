package com.lushi.secouriste

import android.content.Context
import android.os.Build
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.materialswitch.MaterialSwitch
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.network.MqttManager
import com.lushi.secouriste.util.DisponibiliteState
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.net.InetAddress

/**
 * Accueil face à un serveur fictif, sans broker : le secouriste est en service mais ne peut
 * recevoir aucune alerte. Uniquement sur un APK pointant vers 127.0.0.1:38294.
 */
class AccueilTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private val compte = TokenManager(ctx)
    private val serveur = MockWebServer()
    @Volatile private var propositions = "[]"

    @Before
    fun preparer() {
        assumeTrue(BuildConfig.API_BASE_URL == "http://127.0.0.1:38294/api/")
        for (p in listOf("ACCESS_COARSE_LOCATION", "ACCESS_FINE_LOCATION", "POST_NOTIFICATIONS")) {
            if (p != "POST_NOTIFICATIONS" || Build.VERSION.SDK_INT >= 33) {
                instr.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.$p")
            }
        }
        serveur.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val data = when (request.path) {
                    "/api/secouristes/moi" -> """{"statut":"en_service"}"""
                    "/api/secouristes/mes-propositions" -> propositions
                    else -> "[]"
                }
                return MockResponse().setBody("""{"success":true,"data":$data}""")
            }
        }
        serveur.start(InetAddress.getByName("127.0.0.1"), 38294)
        compte.saveToken("test-local")
        compte.saveEnService(true)
        ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit()
            .putBoolean("batterie_proposee", true).apply()
    }

    @After
    fun nettoyer() {
        instr.runOnMainSync {
            InterventionService.arreter(ctx)
            MqttManager.deconnecter()
            DisponibiliteState.reinitialiser()
        }
        compte.clear()
        ctx.getSharedPreferences("secouriste_prefs", Context.MODE_PRIVATE).edit().commit()
        serveur.shutdown()
    }

    @Test
    fun uneAlerteProposeeNeCotoiePasAucuneIntervention() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            attendre("accueil vide annoncé") { scenario.visible(R.id.tv_vide) }
            propositions = """[{"tentative_id":"t","alerte_id":"1","type_incident":"medical","latitude":0,"longitude":0,"distance_metres":350}]"""
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            attendre("alerte proposée") { scenario.visible(R.id.card_nouvelle) }
            assertTrue("message vide encore affiché", !scenario.visible(R.id.tv_vide))
        }
    }

    @Test
    fun lAbsenceDeConnexionNEstSignaleeQuEnService() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            attendre("en service") { scenario.texte(R.id.tv_service) == ctx.getString(R.string.en_service) }
            assertTrue("prévenu avant d'avoir pu se connecter", !scenario.visible(R.id.tv_injoignable))
            attendre("avertissement sans connexion") { scenario.visible(R.id.tv_injoignable) }
            scenario.onActivity { DisponibiliteState.definir(false) }
            attendre("hors service") { scenario.texte(R.id.tv_service) == ctx.getString(R.string.hors_service) }
            assertTrue("avertissement inutile hors service", !scenario.visible(R.id.tv_injoignable))
            scenario.onActivity {
                assertEquals(false, it.findViewById<MaterialSwitch>(R.id.switch_dispo).isChecked)
            }
        }
    }

    private fun ActivityScenario<MainActivity>.visible(id: Int): Boolean {
        var visible = false
        onActivity { visible = it.findViewById<View>(id)?.isShown == true }
        return visible
    }

    private fun ActivityScenario<MainActivity>.texte(id: Int): String? {
        var texte: String? = null
        onActivity { texte = it.findViewById<TextView>(id)?.text?.toString() }
        return texte
    }

    private fun attendre(attendu: String, condition: () -> Boolean) {
        repeat(100) {
            if (condition()) return
            Thread.sleep(200)
        }
        throw AssertionError("Absent : $attendu")
    }
}

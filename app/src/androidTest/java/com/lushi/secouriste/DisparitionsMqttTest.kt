package com.lushi.secouriste

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.MqttIdentifiants
import com.lushi.secouriste.data.network.MqttManager
import com.lushi.secouriste.util.DisponibiliteState
import okhttp3.mockwebserver.*
import org.eclipse.paho.client.mqttv3.MqttClient
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.net.InetAddress
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/** Uniquement sur émulateur jetable, avec le broker local décrit dans le README. */
class DisparitionsMqttTest {
    private val instr = InstrumentationRegistry.getInstrumentation()
    private val ctx = instr.targetContext
    private val actif = AtomicBoolean(false)
    private val lectures = AtomicInteger()
    private val id = "00000000-0000-4000-8000-000000000081"
    private val fiche = """{"id":"$id","ville":"Ville test","age":17,"prenom":"Noa","statut":"non_verifiee","dernier_lieu":"Parc","signalement":"Veste","disparition_at":"2026-01-01T12:00:00.000Z","numero_urgence":"000"}"""

    private fun serveur() = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val data = when (request.path) {
                    "/api/secouristes/moi" -> """{"statut":"en_service"}"""
                    "/api/disparitions" -> if (actif.get()) "[$fiche]" else "[]"
                    "/api/disparitions/$id" -> {
                        if (request.getHeader("Authorization") != "Bearer test-local") return MockResponse().setResponseCode(401)
                        if (!actif.get()) return MockResponse().setResponseCode(404)
                        if (lectures.getAndIncrement() == 0) return MockResponse().setResponseCode(503)
                        fiche
                    }
                    else -> "[]"
                }
                return MockResponse().setBody("""{"success":true,"data":$data}""")
            }
        }
        start(InetAddress.getByName("127.0.0.1"), 38294)
    }

    @Test fun enServiceRepriseDoublonRetraitEtArret() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("brokerLocal") == "oui")
        check(BuildConfig.DEBUG && BuildConfig.API_BASE_URL == "http://127.0.0.1:38294/api/" &&
            BuildConfig.MQTT_URL == "tcp://127.0.0.1:38295")
        val api = serveur()
        val client = MqttClient(BuildConfig.MQTT_URL, "simulation8", MemoryPersistence())
        val compte = TokenManager(ctx)
        val notifications = ctx.getSystemService(NotificationManager::class.java)
        fun avis() = notifications.activeNotifications.filter { it.tag == id }
        fun publier(action: String) {
            val json = """{"disparition_id":"$id","evenement":"$action"}"""
            client.publish("notifications/secouriste/test8", json.toByteArray(), 1, false)
        }
        try {
            client.connect()
            for (permission in listOf("ACCESS_COARSE_LOCATION","ACCESS_FINE_LOCATION","POST_NOTIFICATIONS")) {
                if (permission != "POST_NOTIFICATIONS" || Build.VERSION.SDK_INT >= 33) {
                    instr.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.$permission")
                }
            }
            compte.saveToken("test-local")
            compte.saveUserId("test8")
            compte.saveMqttIdentifiants(MqttIdentifiants("test8","simulation"))
            compte.saveEnService(true)
            ctx.getSharedPreferences("reglages", Context.MODE_PRIVATE).edit().putBoolean("batterie_proposee",true).apply()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                attendre { MqttManager.connecte.value == true }
                scenario.onActivity { it.findViewById<BottomNavigationView>(R.id.bottom_nav).selectedItemId = R.id.nav_disparitions }
                fun etat(texte: String): Boolean {
                    var present = false
                    scenario.onActivity {
                        val vue = it.findViewById<TextView>(R.id.etat_disparitions)
                        present = vue?.text?.contains(texte) == true &&
                            vue.accessibilityLiveRegion == View.ACCESSIBILITY_LIVE_REGION_POLITE
                    }
                    return present
                }
                attendre { etat(ctx.getString(R.string.disparitions_aucune)) }
                actif.set(true)
                publier("nouvelle")
                attendre { avis().size == 1 && etat(ctx.getString(R.string.disparitions_en_cours, 1)) }
                assertTrue(lectures.get() >= 2)
                assertNull(MqttManager.notification.value)
                scenario.onActivity {
                    val bouton = it.findViewById<LinearLayout>(R.id.fiches).getChildAt(0) as TextView
                    assertTrue(bouton.text.contains(ctx.getString(R.string.disparition_non_verifiee)))
                }
                publier("nouvelle")
                attendre { lectures.get() >= 3 }
                assertEquals(1, avis().size)
                actif.set(false)
                publier("retiree")
                attendre { avis().isEmpty() && etat(ctx.getString(R.string.disparitions_aucune)) }
                scenario.onActivity { DisponibiliteState.definir(false) }
                attendre { etat(ctx.getString(R.string.disparitions_hors_service)) }
                actif.set(true)
                val avant = lectures.get()
                publier("nouvelle")
                Thread.sleep(800)
                assertEquals(avant, lectures.get())
                assertTrue(avis().isEmpty())
            }
        } finally {
            instr.runOnMainSync {
                InterventionService.arreter(ctx)
                MqttManager.deconnecter()
                DisponibiliteState.reinitialiser()
            }
            compte.clear()
            if (client.isConnected) client.disconnect()
            client.close()
            api.shutdown()
        }
    }

    private fun attendre(condition: () -> Boolean) {
        repeat(100) {
            if (condition()) return
            Thread.sleep(200)
        }
        fail("État attendu absent")
    }
}

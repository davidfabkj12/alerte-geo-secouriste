package com.lushi.secouriste.data.network

import com.lushi.secouriste.data.model.MqttIdentifiants
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MqttManagerTest {

    private val ids = MqttIdentifiants("sec-1", "secret")

    @Test
    fun `client du meme compte en cours de connexion conserve`() {
        // Défaut corrigé : seul un client déjà connecté était conservé ; un second appel
        // pendant la connexion créait un doublon au même clientId.
        assertTrue(MqttManager.clientAConserver(true, "u1", ids, "u1", ids))
    }

    @Test
    fun `aucun client existant`() {
        assertFalse(MqttManager.clientAConserver(false, null, null, "u1", ids))
    }

    @Test
    fun `autre compte`() {
        assertFalse(MqttManager.clientAConserver(true, "u1", ids, "u2", ids))
    }

    @Test
    fun `identifiants personnels recus apres un repli sur les identifiants partages`() {
        assertFalse(MqttManager.clientAConserver(true, "u1", null, "u1", ids))
    }

    @Test
    fun `identifiants identiques mais instances differentes`() {
        assertTrue(MqttManager.clientAConserver(true, "u1", ids, "u1", MqttIdentifiants("sec-1", "secret")))
    }
}

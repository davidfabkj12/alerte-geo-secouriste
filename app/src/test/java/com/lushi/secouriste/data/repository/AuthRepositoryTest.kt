package com.lushi.secouriste.data.repository

import com.lushi.secouriste.data.local.TokenManager
import com.lushi.secouriste.data.model.AuthData
import com.lushi.secouriste.data.model.AuthResponse
import com.lushi.secouriste.data.model.MqttIdentifiants
import com.lushi.secouriste.data.model.MqttIdentifiantsResponse
import com.lushi.secouriste.data.model.UserData
import com.lushi.secouriste.data.network.ApiService
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import retrofit2.Response

class AuthRepositoryTest {

    private lateinit var api: ApiService
    private lateinit var tokenManager: TokenManager
    private lateinit var repo: AuthRepository

    private val ids = MqttIdentifiants("s1", "mot-de-passe-derive")
    private fun utilisateur(role: String) =
        UserData("s1", "Secouriste", "Demo", "s@alerte.cd", "+243970000003", role)

    @Before
    fun setup() {
        api = mockk()
        tokenManager = mockk(relaxed = true)
        repo = AuthRepository(api, tokenManager)
    }

    @Test
    fun `login secouriste - token et identifiants MQTT memorises`() = runTest {
        coEvery { api.login(any()) } returns
            Response.success(AuthResponse(true, null, AuthData("jeton", utilisateur("secouriste"), ids)))

        val r = repo.login("s@alerte.cd", "motdepasse")

        assertTrue(r is AuthResult.Success)
        verify { tokenManager.saveToken("jeton") }
        verify { tokenManager.saveMqttIdentifiants(ids) }
    }

    @Test
    fun `compte citoyen - refuse dans l'app secouriste, rien n'est memorise`() = runTest {
        coEvery { api.login(any()) } returns
            Response.success(AuthResponse(true, null, AuthData("jeton", utilisateur("citoyen"))))

        val r = repo.login("c@alerte.cd", "motdepasse")

        assertEquals("Ce compte n'est pas un compte secouriste.", (r as AuthResult.Error).message)
        verify(exactly = 0) { tokenManager.saveToken(any()) }
    }

    @Test
    fun `compte suspendu (403) - message du serveur`() = runTest {
        coEvery { api.login(any()) } returns Response.error(
            403,
            """{"success":false,"message":"Compte suspendu. Contactez un administrateur."}"""
                .toResponseBody("application/json".toMediaTypeOrNull())
        )

        val r = repo.login("s@alerte.cd", "motdepasse")

        assertEquals("Compte suspendu. Contactez un administrateur.", (r as AuthResult.Error).message)
    }

    @Test
    fun `identifiantsMqtt deja memorises - aucun appel reseau`() = runTest {
        every { tokenManager.getMqttIdentifiants() } returns ids

        assertEquals(ids, repo.identifiantsMqtt())
        coVerify(exactly = 0) { api.identifiantsMqtt(any()) }
    }

    @Test
    fun `identifiantsMqtt absents - demandes au backend puis memorises`() = runTest {
        every { tokenManager.getMqttIdentifiants() } returns null
        every { tokenManager.getToken() } returns "jeton"
        coEvery { api.identifiantsMqtt("Bearer jeton") } returns
            Response.success(MqttIdentifiantsResponse(true, null, ids))

        assertEquals(ids, repo.identifiantsMqtt())
        verify { tokenManager.saveMqttIdentifiants(ids) }
    }

    @Test
    fun `identifiantsMqtt hors reseau - null sans exception`() = runTest {
        every { tokenManager.getMqttIdentifiants() } returns null
        every { tokenManager.getToken() } returns "jeton"
        coEvery { api.identifiantsMqtt(any()) } throws java.io.IOException()

        assertNull(repo.identifiantsMqtt())
    }
}

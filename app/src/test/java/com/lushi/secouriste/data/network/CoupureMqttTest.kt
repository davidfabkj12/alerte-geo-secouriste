package com.lushi.secouriste.data.network

import android.content.Context
import com.lushi.secouriste.data.model.MqttIdentifiants
import io.mockk.mockk
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Le broker ferme la connexion d'un compte suspendu dès qu'il recharge ses comptes : c'est
 * le signal le plus rapide pour que le service vérifie la session.
 */
class CoupureMqttTest {

    private val coupures = AtomicInteger()
    private val broker = FauxBroker()

    @After
    fun nettoyer() {
        MqttManager.surCoupure = null
        MqttManager.deconnecter()
        broker.close()
    }

    @Test
    fun `la fermeture par le broker est signalee`() {
        val signal = CountDownLatch(1)
        MqttManager.surCoupure = { coupures.incrementAndGet(); signal.countDown() }
        connecter()
        broker.connexionEtablie().close()
        assertTrue("coupure signalée", signal.await(5, TimeUnit.SECONDS))
    }

    @Test
    fun `la deconnexion demandee par l app n est pas signalee`() {
        MqttManager.surCoupure = { coupures.incrementAndGet() }
        connecter()
        broker.connexionEtablie()
        MqttManager.deconnecter()
        Thread.sleep(1000)
        assertEquals(0, coupures.get())
    }

    private fun connecter() = MqttManager.connecter(
        mockk<Context>(relaxed = true), "sec-1", MqttIdentifiants("sec-1", "secret"), broker.url
    )

    /** Accepte toute connexion (CONNACK 0) et n'envoie rien d'autre. */
    private class FauxBroker : AutoCloseable {
        private val serveur = ServerSocket(0, 5, InetAddress.getLoopbackAddress())
        val url = "tcp://127.0.0.1:${serveur.localPort}"
        private val etablies = LinkedBlockingQueue<Socket>()

        init {
            thread(isDaemon = true) {
                while (true) {
                    val s = try { serveur.accept() } catch (_: IOException) { break }
                    try {
                        val entree = DataInputStream(s.getInputStream())
                        lirePaquet(entree) // CONNECT
                        s.getOutputStream().apply { write(byteArrayOf(0x20, 0x02, 0x00, 0x00)); flush() }
                        lirePaquet(entree) // SUBSCRIBE, envoyé une fois la connexion établie
                        etablies.put(s)
                    } catch (_: IOException) {
                        s.close()
                    }
                }
            }
        }

        fun connexionEtablie(): Socket =
            checkNotNull(etablies.poll(5, TimeUnit.SECONDS)) { "aucune connexion établie" }

        override fun close() {
            serveur.close()
            etablies.forEach { it.close() }
        }

        private fun lirePaquet(entree: DataInputStream) {
            entree.readUnsignedByte()
            var longueur = 0
            var facteur = 1
            do {
                val octet = entree.readUnsignedByte()
                longueur += (octet and 0x7F) * facteur
                facteur *= 128
            } while (octet and 0x80 != 0)
            entree.readFully(ByteArray(longueur))
        }
    }
}

package com.lushi.secouriste.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class QualitePositionTest {

    private val maintenant = QualitePosition.instantMs("2026-12-19T18:00:00.000Z")!!

    @Test
    fun `position precise et recente sans avertissement`() {
        val q = QualitePosition.evaluer(12.0, "2026-12-19T17:59:30.000Z", maintenant)
        assertFalse(q.douteuse)
    }

    @Test
    fun `informations absentes (application ancienne) sans avertissement`() {
        assertFalse(QualitePosition.evaluer(null, null, maintenant).douteuse)
    }

    @Test
    fun `position approximative au-dela de 100 m`() {
        val q = QualitePosition.evaluer(1234.6, null, maintenant)
        assertEquals(1235, q.precisionM)
        assertNull(q.ageMinutes)
        assertTrue(q.douteuse)
    }

    @Test
    fun `100 m pile reste precise`() {
        assertNull(QualitePosition.evaluer(100.0, null, maintenant).precisionM)
    }

    @Test
    fun `position de plus de 2 minutes`() {
        val q = QualitePosition.evaluer(8.0, "2026-12-19T17:52:00.000Z", maintenant)
        assertEquals(8L, q.ageMinutes)
        assertNull(q.precisionM)
    }

    @Test
    fun `2 minutes pile reste recente`() {
        assertNull(QualitePosition.evaluer(null, "2026-12-19T17:58:00.000Z", maintenant).ageMinutes)
    }

    @Test
    fun `heure sans millisecondes acceptee, heure illisible ignoree`() {
        assertEquals(10L, QualitePosition.evaluer(null, "2026-12-19T17:50:00Z", maintenant).ageMinutes)
        assertNull(QualitePosition.evaluer(null, "hier", maintenant).ageMinutes)
    }

    @Test
    fun `distance lisible en metres puis en kilometres`() {
        assertEquals("350 m", QualitePosition.distanceLisible(350))
        assertEquals("1,2 km", QualitePosition.distanceLisible(1235))
    }
}

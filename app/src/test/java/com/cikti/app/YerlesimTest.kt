package com.cikti.app

import com.cikti.app.belge.YatayYon
import com.cikti.app.belge.Yerlestirici
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class YerlesimTest {
    private val g = 2480f
    private val y = 3508f

    private fun nokta(beklenenX: Float, beklenenY: Float, gercek: Pair<Float, Float>, tolerans: Float = 2f) {
        assertEquals("x", beklenenX, gercek.first, tolerans)
        assertEquals("y", beklenenY, gercek.second, tolerans)
    }

    @Test
    fun dikeySayfaDondurulmezVeKagidiDoldurur() {
        val l = Yerlestirici.hesapla(595f, 842f, g, y, 0f, YatayYon.SOLA)
        assertFalse(l.donduruldu)
        nokta(0f, 0f, l.donusum.uygula(0f, 0f), 3f)
        nokta(g, y, l.donusum.uygula(595f, 842f), 3f)
    }

    @Test
    fun yataySayfaUstuSolaGelecekBicimdeDoner() {
        val l = Yerlestirici.hesapla(842f, 595f, g, y, 0f, YatayYon.SOLA)
        assertTrue(l.donduruldu)
        // Sayfanın sol üst köşesi kâğıdın sol altına, sağ üst köşesi sol üstüne gider: üst kenar solda.
        nokta(0f, y, l.donusum.uygula(0f, 0f), 3f)
        nokta(0f, 0f, l.donusum.uygula(842f, 0f), 3f)
        nokta(g, y, l.donusum.uygula(0f, 595f), 3f)
        nokta(g, 0f, l.donusum.uygula(842f, 595f), 3f)
    }

    @Test
    fun yataySayfaUstuSagaGelecekBicimdeDoner() {
        val l = Yerlestirici.hesapla(842f, 595f, g, y, 0f, YatayYon.SAGA)
        assertTrue(l.donduruldu)
        nokta(g, 0f, l.donusum.uygula(0f, 0f), 3f)
        nokta(g, y, l.donusum.uygula(842f, 0f), 3f)
        nokta(0f, 0f, l.donusum.uygula(0f, 595f), 3f)
    }

    @Test
    fun kenarBosluguBirakilirVeOrtalanir() {
        val kenar = 59f
        val l = Yerlestirici.hesapla(1000f, 1000f, g, y, kenar, YatayYon.SOLA)
        assertFalse(l.donduruldu)
        assertEquals(g - 2 * kenar, l.genislik, 0.5f)
        assertEquals((y - l.yukseklik) / 2f, l.ust, 0.5f)
        nokta(kenar, (y - l.yukseklik) / 2f, l.donusum.uygula(0f, 0f), 1f)
    }

    @Test
    fun yatayKagittaDikeySayfaDoner() {
        val l = Yerlestirici.hesapla(595f, 842f, y, g, 0f, YatayYon.SOLA)
        assertTrue(l.donduruldu)
    }

    @Test
    fun kucukSayfaBuyutulur() {
        val l = Yerlestirici.hesapla(100f, 141f, g, y, 0f, YatayYon.SOLA)
        assertTrue(l.olcek > 20f)
        assertTrue(l.genislik <= g + 0.5f && l.yukseklik <= y + 0.5f)
    }
}

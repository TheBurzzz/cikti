package com.cikti.app.kopru

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Uçtan uca deneme: bilgisayardaki alıcı (bilgisayar/test "Deneme alici") çalışırken telefonun
 * protokolünü gerçek bir ntfy sunucusu üzerinden dener. Yalnız CIKTI_NTFY (sunucu adresi) ve
 * CIKTI_GIZLI (alıcının gizli anahtarı, base64url) verildiğinde çalışır.
 */
class KopruCanliTest {

    private fun kanal(): BilgisayarKanali? {
        val sunucu = System.getenv("CIKTI_NTFY") ?: return null
        val gizli = System.getenv("CIKTI_GIZLI") ?: return null
        return BilgisayarKanali(Anahtarlar(Taban64Url.coz(gizli)), Ntfy(sunucu))
    }

    @Test
    fun yoklaVeYazdir() {
        val k = kanal()
        assumeTrue(k != null)
        k!!
        val c = k.yokla(sureMs = 20_000)
        assertNotNull("bilgisayar cevap vermedi", c)
        assertEquals("hazir", c!!.durum)
        println("Bilgisayar: ${c.bilgisayar} · yazıcı: ${c.yazici} · sürüm: ${c.surum}")

        // Küçük iş: tek dilim.
        val no1 = BilgisayarKanali.yeniNo()
        val kucuk = listOf(Random(1).nextBytes(300_000), Random(2).nextBytes(250_000))
        val s1 = k.isGonder(no1, "Küçük iş", 2, false, 200, kucuk)
        val c1 = k.cevapBekle(no1, s1, 30_000)
        assertNotNull("küçük işe cevap gelmedi", c1)
        assertEquals("yazdirildi", c1!!.durum)
        assertEquals(4, c1.sayfa)

        // Büyük iş: üç dilim (ntfy ek sınırı 2 MB).
        val no2 = BilgisayarKanali.yeniNo()
        val buyuk = List(5) { Random(10 + it).nextBytes(900_000) }
        var son = 0L
        val s2 = k.isGonder(no2, "Büyük iş", 1, true, 200, buyuk) { giden, toplam -> son = giden; assertTrue(giden <= toplam) }
        assertTrue(son > 4_500_000)
        val c2 = k.cevapBekle(no2, s2, 60_000)
        assertNotNull("büyük işe cevap gelmedi", c2)
        assertEquals("yazdirildi", c2!!.durum)
        assertEquals(5, c2.sayfa)

        // Hemen iptal edilen iş yazdırılmamalı.
        val no3 = BilgisayarKanali.yeniNo()
        val s3 = k.isGonder(no3, "İptal edilen", 1, false, 200, listOf(Random(3).nextBytes(1000)))
        k.iptal(no3)
        assertNull("iptal edilen iş yazdırıldı", k.cevapBekle(no3, s3, 8_000))
    }

    /** Tarama: klasör listesi (büyük cevap ek olarak gelir), müşteri/grup klasörüne PDF kaydı ve yazdırma. */
    @Test
    fun taramaKaydedilirVeYazdirilir() {
        val k = kanal()
        assumeTrue(k != null)
        k!!
        val (kok, liste) = k.klasorler(sureMs = 20_000)
        assertEquals("arsiv", kok)
        assertEquals(listOf("CIRCUS"), liste.first { it.ad == "LYKKA" }.gruplar)
        assertEquals(300, liste.first { it.ad == "BUYUK MUSTERI" }.gruplar.size)

        val dikey = javaClass.getResourceAsStream("/tarama-dikey.jpg")!!.readBytes()
        val yatay = javaClass.getResourceAsStream("/tarama-yatay.jpg")!!.readBytes()
        fun tara(musteri: String, grup: String, ad: String, yazdir: Boolean = true): BilgisayarKanali.Cevap {
            val no = BilgisayarKanali.yeniNo()
            val s = k.taramaGonder(no, musteri, grup, ad, 1, false, yazdir, "sola", 5f, listOf(dikey, yatay))
            return k.cevapBekle(no, s, 30_000) ?: throw AssertionError("taramaya cevap gelmedi: $ad")
        }

        // Var olan klasörler harf farkı gözetmeden bulunur.
        val c1 = tara("lykka", "circus", "CAROLINNE")
        assertEquals("tamam", c1.durum)
        assertEquals("LYKKA › CIRCUS › CAROLINNE.pdf", c1.kayit)
        assertTrue(c1.yazdirildi)
        assertEquals(2, c1.sayfa)
        // Aynı ad: " 1" eklenir.
        assertEquals("LYKKA › CIRCUS › CAROLINNE 1.pdf", tara("LYKKA", "CIRCUS", "CAROLINNE.pdf").kayit)
        // Türkçe İ ile yazılan müşteri, var olan klasöre gider.
        assertEquals("SORGENFRI › ANNEMONE › FARIAM.pdf", tara("SORGENFRİ", "annemone", "FARIAM").kayit)
        // Yeni müşteri ve grup klasörü açılır; yazdırmadan yalnız kayıt.
        val c4 = tara("YENİ MÜŞTERİ", "GRUP 1", "DENEME", yazdir = false)
        assertEquals("YENİ MÜŞTERİ › GRUP 1 › DENEME.pdf", c4.kayit)
        assertTrue(!c4.yazdirildi)
    }
}

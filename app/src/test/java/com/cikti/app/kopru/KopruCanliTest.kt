package com.cikti.app.kopru

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    /**
     * Yazdırma izleme (2.0): alıcının sahte yazıcısı adında KAGITBITER geçen işte kâğıdı bitirip devam ettirir,
     * YARIM geçen işte kâğıdı sıkıştırıp işi iptal eder. Telefon ara durumları ve son cevabı alır.
     */
    @Test
    fun yazdirmaIzlenir() {
        val k = kanal()
        assumeTrue(k != null)
        k!!
        val sayfalar = List(2) { Random(20 + it).nextBytes(50_000) }

        val no1 = BilgisayarKanali.yeniNo()
        val s1 = k.isGonder(no1, "KAGITBITER deneme", 1, false, 200, sayfalar)
        val aralar1 = mutableListOf<BilgisayarKanali.Cevap>()
        val c1 = k.cevaplariBekle(no1, s1, 30_000, 30_000) { aralar1 += it }
        assertNotNull("kâğıdı biten işe son cevap gelmedi", c1)
        // Sorun 4 sn dolmadan çıktığı için ayrıca "basiliyor" denmez (ntfy mesajı harcanmasın).
        assertEquals(listOf("sorun", "devam"), aralar1.map { it.durum })
        assertEquals("kagit-bitti", aralar1[0].sorun)
        assertEquals("yazdirildi", c1!!.durum)
        assertTrue(c1.sorunVardi)
        assertEquals("kagit-bitti", c1.sorun)

        val no2 = BilgisayarKanali.yeniNo()
        val bes = List(5) { Random(30 + it).nextBytes(20_000) }
        val s2 = k.isGonder(no2, "YARIM deneme", 1, false, 200, bes)
        val aralar2 = mutableListOf<BilgisayarKanali.Cevap>()
        val c2 = k.cevaplariBekle(no2, s2, 30_000, 30_000) { aralar2 += it }
        assertNotNull("yarım kalan işe son cevap gelmedi", c2)
        assertEquals(listOf("sorun"), aralar2.map { it.durum })
        assertEquals("kagit-sikisti", aralar2[0].sorun)
        assertEquals("yarim", c2!!.durum)
        assertEquals(2, c2.basilan)
        assertEquals(5, c2.toplam)
        assertEquals("kagit-sikisti", c2.sorun)

        // Sorunsuz ama uzun süren iş: "basiliyor", sonra "yazdirildi". Hemen biten iş: yalnız "yazdirildi".
        for ((ad, beklenen) in listOf("UZUN deneme" to listOf("basiliyor"), "KISA deneme" to emptyList())) {
            val no = BilgisayarKanali.yeniNo()
            val s = k.isGonder(no, ad, 1, false, 200, sayfalar)
            val aralar = mutableListOf<BilgisayarKanali.Cevap>()
            val c = k.cevaplariBekle(no, s, 30_000, 30_000) { aralar += it }
            assertNotNull("$ad: son cevap gelmedi", c)
            assertEquals(ad, beklenen, aralar.map { it.durum })
            assertEquals(ad, "yazdirildi", c!!.durum)
            assertFalse(ad, c.sorunVardi)
        }

        // Eski telefonlar ("izle" yok) kuyruğa gönderilince hemen tek cevap alır.
        val no3 = BilgisayarKanali.yeniNo()
        val s3 = k.isGonder(no3, "KAGITBITER eski", 1, false, 200, sayfalar, izle = false)
        val c3 = k.cevapBekle(no3, s3, 30_000)
        assertNotNull(c3)
        assertEquals("yazdirildi", c3!!.durum)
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
        // Bilgisayar 2.0+: grupların içeriği de gelir.
        val circus = liste.first { it.ad == "LYKKA" }.bilgiler["CIRCUS"]
        assertNotNull("grup ayrıntısı gelmedi", circus)
        assertTrue(circus!!.tarih.matches(Regex("\\d{4}-\\d{2}-\\d{2}")))
        println("LYKKA › CIRCUS: ${circus.pdf} PDF, son ${circus.tarih}")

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

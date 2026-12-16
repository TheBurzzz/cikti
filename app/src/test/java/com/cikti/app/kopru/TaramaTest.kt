package com.cikti.app.kopru

import com.cikti.app.tarama.GrupAdi
import com.cikti.app.tarama.TaramaSayfasi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tarama için saf işlevler: klasör listesi, sürüm karşılaştırma, ad temizleme ve harf katlama. */
class TaramaTest {

    @Test
    fun klasorListesiCozulur() {
        val l = BilgisayarKanali.klasorListesiCoz("LYKKA\tCIRCUS\tCOSMEA GRUBU\nSORGENFRI\nBELLA DI NOTTE\tAMALIA\n\n")
        assertEquals(3, l.size)
        assertEquals("LYKKA", l[0].ad)
        assertEquals(listOf("CIRCUS", "COSMEA GRUBU"), l[0].gruplar)
        assertEquals(emptyList<String>(), l[1].gruplar)
        assertEquals("BELLA DI NOTTE", l[2].ad)
        assertEquals(0, BilgisayarKanali.klasorListesiCoz("").size)
    }

    @Test
    fun klasorAyrintilariEklenir() {
        val l = BilgisayarKanali.klasorListesiCoz("LYKKA\tCIRCUS\tSOFT BASICS\nSORGENFRI\tANNEMONE")
        val b = BilgisayarKanali.klasorBilgileriCoz("Lykka\tCIRCUS\t3\t2026-11-12\nSORGENFRI\tANNEMONE\t0\t\nbozuk satır\n")
        val e = BilgisayarKanali.bilgileriEkle(l, b)
        assertEquals(BilgisayarKanali.GrupBilgisi(3, "2026-11-12"), e[0].bilgiler["CIRCUS"])
        assertNull(e[0].bilgiler["SOFT BASICS"])
        assertEquals(BilgisayarKanali.GrupBilgisi(0, ""), e[1].bilgiler["ANNEMONE"])
        // Saklanıp geri okunur.
        val geri = BilgisayarKanali.bilgileriEkle(l, BilgisayarKanali.klasorBilgileriCoz(BilgisayarKanali.klasorBilgileriMetni(e)))
        assertEquals(e, geri)
    }

    /** Ofisteki klasör adlarına benzeyen adlarla: aynı grubun numaralı/tarihli klasörleri bulunur, yeni klasöre numara önerilir. */
    @Test
    fun ayniGrubunKlasorleriBulunur() {
        val numarali = listOf("AMALIA", "SIRENA", "SIRENA 3", "SIRENA2", "NOVA PYJ - 40210")
        assertEquals(listOf("SIRENA", "SIRENA2", "SIRENA 3"), GrupAdi.benzerler("sirena", numarali))
        assertEquals(listOf("SIRENA 3", "SIRENA", "SIRENA2"), GrupAdi.benzerler("SIRENA 3", numarali))
        assertEquals("SIRENA 4", GrupAdi.yeniAd("SIRENA", numarali))
        assertEquals("SIRENA 4", GrupAdi.yeniAd("Sırena 3", numarali))
        assertEquals("SIRENA 5", GrupAdi.yeniAd("SIRENA 5", numarali)) // boştaysa yazıldığı gibi
        assertEquals(emptyList<String>(), GrupAdi.benzerler("SIR", numarali))
        assertEquals(listOf("NOVA PYJ - 40210"), GrupAdi.benzerler("NOVA PYJ - 40210", numarali)) // 40210 numara değil
        assertEquals(emptyList<String>(), GrupAdi.benzerler("NOVA PYJ", numarali))

        val tireli = listOf("CIRCUS", "SOFT BASICS", "SOFT BASICS - 2")
        assertEquals(listOf("SOFT BASICS", "SOFT BASICS - 2"), GrupAdi.benzerler("SOFT BASİCS", tireli))
        assertEquals("SOFT BASICS 3", GrupAdi.yeniAd("SOFT BASICS", tireli))
        assertEquals("CIRCUS 2", GrupAdi.yeniAd("CIRCUS", tireli))
        assertEquals("YENİ GRUP", GrupAdi.yeniAd("YENİ GRUP", tireli))

        val tarihli = listOf("ANNEMONE 3.06.2026", "FARIAM")
        assertEquals(listOf("ANNEMONE 3.06.2026"), GrupAdi.benzerler("ANNEMONE", tarihli))
        assertEquals("ANNEMONE", GrupAdi.yeniAd("ANNEMONE", tarihli))
        assertEquals("ANNEMONE 2", GrupAdi.yeniAd("ANNEMONE 3.06.2026", tarihli))

        // Kod gibi adlar ve ölçü aralıkları numara sayılmaz.
        val kodlu = listOf("25-002", "25-003", "25-0030")
        assertEquals(listOf("25-002"), GrupAdi.benzerler("25-002", kodlu))
        assertEquals(emptyList<String>(), GrupAdi.benzerler("25-005", kodlu))
        assertNull(GrupAdi.numara("TILDA 28-30"))
        assertEquals("TILDA 28-30", GrupAdi.govde("TILDA 28-30"))
        assertEquals(4, GrupAdi.numara("SIRENA (4)"))
        assertTrue(GrupAdi.var_("sırena 3", numarali))
        assertFalse(GrupAdi.var_("", numarali))
    }

    @Test
    fun surumlerKarsilastirilir() {
        assertTrue(BilgisayarKanali.surumKarsilastir("1.5", "1.6") < 0)
        assertTrue(BilgisayarKanali.surumKarsilastir("1.6", "1.6") == 0)
        assertTrue(BilgisayarKanali.surumKarsilastir("1.10", "1.6") > 0)
        assertTrue(BilgisayarKanali.surumKarsilastir("1.1.0", "1.6") < 0)
        assertTrue(BilgisayarKanali.surumKarsilastir("2.0", "1.6") > 0)
    }

    @Test
    fun adlarTemizlenir() {
        assertEquals("FARIAM", TaramaSayfasi.adTemizle("  FARIAM.pdf "))
        assertEquals("A B C", TaramaSayfasi.adTemizle("A/B:C"))
        assertEquals("AMALIA 49652", TaramaSayfasi.adTemizle("AMALIA   49652..."))
        assertEquals("", TaramaSayfasi.adTemizle(" ?* "))
    }

    @Test
    fun turkceHarflerKatlanir() {
        assertEquals(TaramaSayfasi.katla("CAROLINNE"), TaramaSayfasi.katla("CAROLİNNE"))
        assertEquals(TaramaSayfasi.katla("sorgenfri"), TaramaSayfasi.katla("SORGENFRİ"))
        assertEquals("modalt ic uretim", TaramaSayfasi.katla("Modalt  İç Üretim"))
        assertEquals("basic-solid grubu", TaramaSayfasi.katla("BASİC-SOLİD GRUBU"))
    }
}

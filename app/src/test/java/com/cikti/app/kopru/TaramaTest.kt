package com.cikti.app.kopru

import com.cikti.app.tarama.TaramaSayfasi
import org.junit.Assert.assertEquals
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

package com.cikti.app.kopru

import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.File
import kotlin.random.Random

/**
 * Bilgisayar tarafıyla (bilgisayar/src/Kopru/Sifre.cs) uyum. Beklenen değerler C# deneme aracının
 * ("Deneme vektor") ürettiği vektörlerdir: gizli = 0..31, IV = 100..115.
 */
class KopruTest {

    private fun gizli() = ByteArray(32) { it.toByte() }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun hexCoz(h: String) = ByteArray(h.length / 2) { h.substring(it * 2, it * 2 + 2).toInt(16).toByte() }

    @Test
    fun anahtarlarBilgisayarlaAyni() {
        val a = Anahtarlar(gizli())
        assertEquals(CS_QR, a.qrMetni())
        assertEquals(CS_KONU, a.konu)
        assertEquals("$CS_KONU-y", a.yanitKonusu)
        assertEquals(CS_SIFRE, hex(a.sifre))
        assertEquals(CS_DOGRULAMA, hex(a.dogrulama))
        val okunan = Anahtarlar.qrdanOku(CS_QR)
        assertNotNull(okunan)
        assertArrayEquals(gizli(), okunan!!.gizli)
        assertNull(Anahtarlar.qrdanOku("https://ornek.com"))
        assertNull(Anahtarlar.qrdanOku("CIKTI1:kisa"))
    }

    @Test
    fun bilgisayarinZarfiAcilirVeAyniZarfUretilir() {
        val a = Anahtarlar(gizli())
        val acik = Zarf.ac(a, hexCoz(CS_ZARF))
        assertEquals(CS_PAKET, hex(acik))
        val p = Paket.oku(acik)
        assertEquals("is", p.baslik.getString("tur"))
        assertEquals("Üretim ŞĞÇ.pdf", p.baslik.getString("ad"))
        assertEquals(2, p.baslik.getInt("kopya"))
        assertEquals(2, p.parcalar.size)
        assertArrayEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 9), p.parcalar[1])
        val iv = ByteArray(16) { (100 + it).toByte() }
        assertEquals(CS_ZARF, hex(Zarf.kapat(a, hexCoz(CS_PAKET), iv)))
    }

    @Test
    fun bozukZarfReddedilir() {
        val a = Anahtarlar(gizli())
        val z = hexCoz(CS_ZARF)
        z[30] = (z[30].toInt() xor 1).toByte()
        try {
            Zarf.ac(a, z)
            fail("bozuk zarf açıldı")
        } catch (_: ZarfHatasi) {
        }
        try {
            Zarf.ac(Anahtarlar(ByteArray(32) { 7 }), hexCoz(CS_ZARF))
            fail("başka anahtarla açıldı")
        } catch (_: ZarfHatasi) {
        }
    }

    @Test
    fun buyukIsDilimlereBolunupBirlesir() {
        val a = Anahtarlar(gizli())
        val kanal = BilgisayarKanali(a)
        val sayfalar = List(3) { Random(it).nextBytes(1_700_000) }
        val is_ = Paket(JSONObject().put("tur", "is").put("no", "n1").put("sayfa", 3), sayfalar).yaz()
        val zarflar = kanal.parcala(is_, "n1")
        assertEquals(3, zarflar.size)
        val dilimler = zarflar.mapIndexed { i, z ->
            assertTrue("dilim ntfy sınırını aşıyor: ${z.size}", z.size < 2 * 1024 * 1024)
            val p = Paket.oku(Zarf.ac(a, z))
            assertEquals("parca", p.baslik.getString("tur"))
            assertEquals("n1", p.baslik.getString("no"))
            assertEquals(i, p.baslik.getInt("sira"))
            assertEquals(3, p.baslik.getInt("toplam"))
            p.parcalar.single()
        }
        val birlesik = dilimler.reduce { x, y -> x + y }
        assertArrayEquals(is_, birlesik)
        val p = Paket.oku(birlesik)
        assertEquals(3, p.parcalar.size)
        assertArrayEquals(sayfalar[2], p.parcalar[2])
        assertEquals(1, kanal.parcala(ByteArray(10), "k").size)
    }

    /** Bilgisayar tarafının doğrulaması için ("Deneme dogrula") Kotlin vektörlerini yazar. */
    @Test
    fun kotlinVektorleriniYaz() {
        val a = Anahtarlar(gizli())
        val baslik = JSONObject().put("tur", "is").put("no", "deneme-1").put("ad", "Üretim ŞĞÇ.pdf")
            .put("kopya", 2).put("renkli", false).put("sayfa", 2)
        val paket = Paket(baslik, listOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3), byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 9))).yaz()
        val zarf = Zarf.kapat(a, paket)
        val v = JSONObject()
            .put("qr", a.qrMetni())
            .put("konu", a.konu)
            .put("sifre", hex(a.sifre))
            .put("dogrulama", hex(a.dogrulama))
            .put("paket", hex(paket))
            .put("zarf", hex(zarf))
        File("build").mkdirs()
        File("build/kopru-vektor-kotlin.json").writeText(v.toString())
    }

    companion object {
        const val CS_QR = "CIKTI1:AAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8"
        const val CS_KONU = "ck-h5y3s4tegzhhizjcwvr62igzdg"
        const val CS_SIFRE = "2283425e58450e45c9b8903a2b98549b97edc0976a68038c6719d2b7e1da9357"
        const val CS_DOGRULAMA = "d9d2877c00f9631a8075a5a1cb707ed90c17ce4e06257c37c6cbc8606ca11858"
        const val CS_PAKET =
            "000000597b22747572223a226973222c226e6f223a2264656e656d652d31222c226164223a22c39c726574696d20c59ec49ec3872e706466" +
                "222c226b6f707961223a322c2272656e6b6c69223a66616c73652c227361796661223a327d00000005ffd801020300000003ffd809"
        const val CS_ZARF =
            "016465666768696a6b6c6d6e6f7071727351519aa5120d8b7ef9ce487c2f3b967ab9b0a5127ea9eeefdeb96b816297ffec855714e9073807fe" +
                "06883bcf25703353b8d4ed7f273e60e0efd8975f93711985c17d46cd2458a338c9d324903ca6f4962ad1d917a5e43c6053ad01f6baa304" +
                "7ed4a594153694d6c8a0703f68d9aaea8b6268c46d9ba1f17ae7bb472fc82110d6c07d1dbce068733058ba4a0e23a2f482"
    }
}

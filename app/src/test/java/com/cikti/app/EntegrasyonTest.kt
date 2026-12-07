package com.cikti.app

import com.cikti.app.belge.YatayYon
import com.cikti.app.belge.Yerlestirici
import com.cikti.app.yazici.IppGrup
import com.cikti.app.yazici.IppIslem
import com.cikti.app.yazici.IppIstemci
import com.cikti.app.yazici.IsIstegi
import com.cikti.app.yazici.PwgBaslik
import com.cikti.app.yazici.PwgSatirKodlayici
import com.cikti.app.yazici.YaziciOzellikleri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.OutputStream
import java.nio.file.Files

/**
 * Gerçek bir IPP sunucusuna (ör. CUPS ippeveprinter) uçtan uca iş gönderir.
 * Yalnızca CIKTI_IPP=host:port tanımlıysa çalışır; normal derlemede atlanır.
 */
class EntegrasyonTest {
    private val adres: String? = System.getenv("CIKTI_IPP")

    @Test
    fun dikeyVeYataySayfaGonderilir() {
        assumeTrue(adres != null)
        val host = adres!!.substringBefore(':')
        val port = adres.substringAfter(':').toInt()
        val istemci = IppIstemci(host, port, "ipp/print")
        val oz = YaziciOzellikleri.coz(istemci.ozellikleriAl())
        println("Yazıcı: $oz")
        assertTrue(oz.pwgVar)

        val renkliIstek = System.getenv("CIKTI_RENKLI") == "1"
        val dpi = oz.pwgCozunurluk()
        val renkli = oz.pwgRenkli(renkliIstek)
        val (g, y) = PwgBaslik.a4Piksel(dpi)
        val kenar = 5f * dpi / 25.4f
        val klasor = Files.createTempDirectory("cikti").toFile()
        val sayfalar = listOf(ornekSayfa(595, 842, "DİKEY"), ornekSayfa(842, 595, "YATAY"))
        val parcalar = sayfalar.mapIndexed { i, s ->
            File(klasor, "s$i.bin").also { f -> f.outputStream().buffered().use { kodla(s, g, y, kenar, renkli, it) } }
        }
        val baslik = PwgBaslik(dpi, g, y, renkli, sayfalar.size)
        System.getenv("CIKTI_DOSYA")?.let { IsIstegi.pwgBirlestir(File(it), baslik, parcalar, 1, false) }

        val gzip = "gzip" in oz.sikistirmalar
        val is_ = IsIstegi.pwgBirlestir(File(klasor, "is.pwg"), baslik, parcalar, 1, gzip)
        val istek = IsIstegi.yazdir(istemci, oz, "Çıktı deneme", "image/pwg-raster", gzip, renkliIstek, null, tam = true)
        val yanit = istemci.gonder(istek, is_, null, 60_000)
        println("Print-Job durumu: 0x%04X, gzip=%s, dpi=%d, renkli=%s".format(yanit.durum, gzip, dpi, renkli))
        assertTrue(yanit.basarili)
        val isNo = yanit.nitelik(IppGrup.IS, "job-id")!!.degerler.first().tamsayi

        var durum = 0
        var nedenler = emptyList<String>()
        repeat(60) {
            if (durum >= 7) return@repeat
            Thread.sleep(500)
            val sorgu = istemci.yeniIstek(IppIslem.GET_JOB_ATTRIBUTES)
                .tamsayi("job-id", isNo)
                .anahtar("requested-attributes", "job-state", "job-state-reasons")
                .bitir()
            val c = istemci.gonder(sorgu, null, null, 10_000)
            durum = c.nitelik("job-state")?.tamsayilar()?.firstOrNull() ?: 0
            nedenler = c.nitelik("job-state-reasons")?.metinler() ?: emptyList()
        }
        println("İş $isNo: durum=$durum, nedenler=$nedenler")
        assertEquals("iş tamamlanmalı (9)", 9, durum)
    }

    @Test
    fun sifreliBaglantiylaOzellikler() {
        assumeTrue(adres != null)
        val host = adres!!.substringBefore(':')
        val port = adres.substringAfter(':').toInt()
        val istemci = IppIstemci(host, port, "ipp/print", guvenli = true)
        val oz = YaziciOzellikleri.coz(istemci.ozellikleriAl())
        assertTrue(istemci.guvenli)
        assertTrue(istemci.yaziciUri.startsWith("ipps://"))
        assertTrue(oz.pwgVar)
        println("IPPS ile özellikler alındı: ${oz.model}")
    }

    /** Basit bir sayfa resmi (ARGB): çerçeve, üstte "yukarı" oku, sol altta turuncu kutu. 2 piksel/punto. */
    private class Resim(val g: Int, val y: Int) {
        val px = IntArray(g * y) { BEYAZ }
        fun kutu(x0: Int, y0: Int, x1: Int, y1: Int, renk: Int) {
            for (yy in maxOf(0, y0) until minOf(y, y1)) for (xx in maxOf(0, x0) until minOf(g, x1)) px[yy * g + xx] = renk
        }
        fun ucgen(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, renk: Int) {
            fun isaret(px_: Float, py: Float, x1: Float, y1: Float, x2: Float, y2: Float) = (px_ - x2) * (y1 - y2) - (x1 - x2) * (py - y2)
            val minX = minOf(ax, bx, cx).toInt(); val maxX = maxOf(ax, bx, cx).toInt()
            val minY = minOf(ay, by, cy).toInt(); val maxY = maxOf(ay, by, cy).toInt()
            for (yy in minY..maxY) for (xx in minX..maxX) {
                val d1 = isaret(xx + .5f, yy + .5f, ax, ay, bx, by)
                val d2 = isaret(xx + .5f, yy + .5f, bx, by, cx, cy)
                val d3 = isaret(xx + .5f, yy + .5f, cx, cy, ax, ay)
                val neg = d1 < 0 || d2 < 0 || d3 < 0
                val poz = d1 > 0 || d2 > 0 || d3 > 0
                if (!(neg && poz) && xx in 0 until g && yy in 0 until y) px[yy * g + xx] = renk
            }
        }
    }

    private fun ornekSayfa(gPt: Int, yPt: Int, @Suppress("UNUSED_PARAMETER") baslik: String): Resim {
        val r = Resim(gPt * 2, yPt * 2)
        val g = r.g; val y = r.y
        r.kutu(36, 36, g - 36, 42, SIYAH); r.kutu(36, y - 42, g - 36, y - 36, SIYAH)
        r.kutu(36, 36, 42, y - 36, SIYAH); r.kutu(g - 42, 36, g - 36, y - 36, SIYAH)
        r.ucgen(g / 2f, 92f, g / 2f - 72f, 200f, g / 2f + 72f, 200f, SIYAH)
        r.kutu(g / 2 - 22, 196, g / 2 + 22, 340, SIYAH)
        r.kutu(60, y - 180, 300, y - 100, TURUNCU)
        return r
    }

    /** Uygulamadaki gibi: Yerlestirici dönüşümüyle A4'e yerleştir (ters eşleme), satır satır PWG kodla. */
    private fun kodla(s: Resim, g: Int, y: Int, kenar: Float, renkli: Boolean, o: OutputStream) {
        val d = Yerlestirici.hesapla(s.g.toFloat(), s.y.toFloat(), g.toFloat(), y.toFloat(), kenar, YatayYon.SOLA).donusum
        val det = d.a * d.d - d.b * d.c
        val bp = if (renkli) 3 else 1
        val kod = PwgSatirKodlayici(o, g, bp)
        val satir = ByteArray(g * bp)
        for (r in 0 until y) {
            for (x in 0 until g) {
                val X = x + .5f - d.e
                val Y = r + .5f - d.f
                val sx = ((d.d * X - d.c * Y) / det).toInt()
                val sy = ((-d.b * X + d.a * Y) / det).toInt()
                val p = if (sx in 0 until s.g && sy in 0 until s.y) s.px[sy * s.g + sx] else BEYAZ
                if (renkli) {
                    satir[x * 3] = (p shr 16).toByte(); satir[x * 3 + 1] = (p shr 8).toByte(); satir[x * 3 + 2] = p.toByte()
                } else {
                    satir[x] = ((((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8).toByte()
                }
            }
            kod.satir(satir)
        }
        kod.bitir()
    }

    private companion object {
        const val BEYAZ = 0xFFFFFFFF.toInt()
        const val SIYAH = 0xFF000000.toInt()
        const val TURUNCU = 0xFFDC3C00.toInt()
    }
}

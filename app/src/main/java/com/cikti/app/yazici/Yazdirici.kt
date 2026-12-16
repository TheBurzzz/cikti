package com.cikti.app.yazici

import android.content.Context
import android.graphics.Bitmap
import com.cikti.app.Ayarlar
import com.cikti.app.KayitliYazici
import com.cikti.app.belge.Cizim
import com.cikti.app.belge.Sayfa
import com.cikti.app.belge.SayfaCizimi
import com.cikti.app.kopru.BilgisayarKanali
import com.cikti.app.pdf.JpegPdfYazici
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.net.SocketTimeoutException

/** Sayfaları doğru yönde kâğıda yerleştirip yazıcıya doğrudan (IPP) gönderir. */
class Yazdirici(private val context: Context, private val ayarlar: Ayarlar) {

    sealed interface Asama {
        data class Hazirlaniyor(val sayfa: Int, val toplam: Int) : Asama
        data class Gonderiliyor(val yuzde: Int, val bilgisayara: Boolean = false) : Asama
        data object Bekleniyor : Asama
        /** Bilgisayar işi yazıcıya verdi; kâğıda çıkması bekleniyor. */
        data class Basiliyor(val sayfa: Int, val bilgisayar: String) : Asama
        /** Yazıcıda sorun var ([kod]: "kagit-bitti", "kagit-sikisti"…); düzelince iş sürer. */
        data class Sorun(val kod: String, val bilgisayar: String) : Asama
    }

    sealed interface Sonuc {
        /**
         * [bilgisayar]: iş bilgisayar üzerinden gittiyse bilgisayarın cevabı. [bilinmiyor]: iş yazıcıya verildi ama
         * bitti haberi beklenmedi (pencere kapatıldı ya da süre doldu); iş bilgisayarda sürer. [sorun]: o arada
         * bildirilen son yazıcı sorunu ("kagit-bitti"…).
         */
        data class Basarili(
            val bilgisayar: BilgisayarKanali.Cevap? = null,
            val bilinmiyor: Boolean = false,
            val sorun: String = "",
        ) : Sonuc
        /** İş yazıcıda bitmeden iptal edildi (kâğıt sıkıştı, iş silindi…). */
        data class Yarim(val cevap: BilgisayarKanali.Cevap) : Sonuc
        data class Hata(val mesaj: String, val yedekOner: Boolean) : Sonuc
    }

    private val klasor = File(context.cacheDir, "is")

    suspend fun yazdir(
        sayfalar: List<Sayfa>,
        kopya: Int,
        renkli: Boolean,
        isAdi: String,
        asama: (Asama) -> Unit,
    ): Sonuc {
        klasor.mkdirs()
        klasor.listFiles()?.forEach { it.delete() }
        // Bilgisayar eşleştiyse ve telefon yazıcının ağında değilse iş bilgisayar üzerinden gider.
        val bilgisayarVar = ayarlar.bilgisayar != null
        val kayitli = ayarlar.yazici
        if (bilgisayarVar && (kayitli == null || !YaziciAgi.ayniAgda(context, kayitli.host))) {
            return BilgisayarYolu(context, ayarlar).yazdir(sayfalar, kopya, renkli, isAdi, asama)
        }
        val baglanti = yaziciyaBaglan()
        if (baglanti is Baglanti.Hata) {
            if (bilgisayarVar) return BilgisayarYolu(context, ayarlar).yazdir(sayfalar, kopya, renkli, isAdi, asama)
            return Sonuc.Hata(baglanti.mesaj(), true)
        }
        val istemci = (baglanti as Baglanti.Tamam).istemci
        val oz = baglanti.oz
        return try {
            when {
                oz.pwgVar -> pwgIle(istemci, oz, sayfalar, kopya, renkli, isAdi, asama)
                oz.pdfVar -> pdfIle(istemci, oz, sayfalar, kopya, renkli, isAdi, asama)
                oz.jpegVar -> jpegIle(istemci, oz, sayfalar, kopya, renkli, isAdi, asama)
                else -> Sonuc.Hata("Yazıcı, uygulamanın gönderebileceği bir biçimi desteklemiyor.", true)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            Sonuc.Hata("Yazıcı cevap vermedi.", true)
        } catch (e: IOException) {
            Sonuc.Hata("Yazıcıyla bağlantı koptu (${e.message}).", true)
        } catch (e: IppHatasi) {
            Sonuc.Hata(e.message ?: "Yazıcının cevabı anlaşılamadı.", true)
        } catch (e: OutOfMemoryError) {
            Sonuc.Hata("Telefonun belleği yetmedi.", true)
        } finally {
            klasor.listFiles()?.forEach { it.delete() }
        }
    }

    sealed interface Baglanti {
        class Tamam(val istemci: IppIstemci, val oz: YaziciOzellikleri) : Baglanti
        class Hata(val neden: String, val wifiYok: Boolean = false) : Baglanti {
            fun mesaj(): String =
                if (wifiYok) "Telefon Wi-Fi'a bağlı değil. Yazıcının bağlı olduğu Wi-Fi'a bağlanıp tekrar dene."
                else "Yazıcıya ulaşılamadı ($neden). Telefon yazıcıyla aynı Wi-Fi ağında olmalı."
        }
    }

    /**
     * Kayıtlı yazıcıya, bulunduğu Wi-Fi ağı üzerinden bağlanır (telefon interneti mobil veriden
     * kullanıyor olsa da). Adresi değişmişse ağda yeniden bulup kaydı günceller.
     */
    suspend fun yaziciyaBaglan(): Baglanti = withContext(Dispatchers.IO) {
        val kayitli = ayarlar.yazici ?: return@withContext Baglanti.Hata("yazıcı seçilmedi")
        if (!YaziciAgi.yerelAgVar(context)) return@withContext Baglanti.Hata("Wi-Fi yok", wifiYok = true)
        val ilk = dene(kayitli)
        if (ilk is Baglanti.Tamam) return@withContext ilk
        val bulunan = YaziciBulucu(context).ara(5_000L).firstOrNull { it.ayni(kayitli) }
        if (bulunan == null || (bulunan.host == kayitli.host && bulunan.port == kayitli.port)) return@withContext ilk
        val yeni = bulunan.kayit()
        ayarlar.yazici = yeni
        dene(yeni)
    }

    private fun dene(k: KayitliYazici): Baglanti = try {
        val ag = YaziciAgi.bul(context, k.host)
        val i = IppIstemci(k.host, k.port, k.yol, YaziciAgi.acici(ag))
        Baglanti.Tamam(i, YaziciOzellikleri.coz(i.ozellikleriAl()))
    } catch (e: Exception) {
        Baglanti.Hata(IppIstemci.hataAciklamasi(e))
    }

    // ---------- PWG Raster (asıl yol) ----------

    private suspend fun pwgIle(
        istemci: IppIstemci, oz: YaziciOzellikleri, sayfalar: List<Sayfa>,
        kopya: Int, renkliIstek: Boolean, isAdi: String, asama: (Asama) -> Unit,
    ): Sonuc {
        val dpi = oz.pwgCozunurluk()
        val renkli = oz.pwgRenkli(renkliIstek)
        val (g, y) = PwgBaslik.a4Piksel(dpi)
        val kenar = ayarlar.kenarMm * dpi / 25.4f
        val yon = ayarlar.yatayYon
        val parcalar = withContext(Cizim.dispatcher) {
            Cizim.kilit.withLock {
                sayfalar.mapIndexed { i, s ->
                    asama(Asama.Hazirlaniyor(i + 1, sayfalar.size))
                    val f = File(klasor, "s$i.bin")
                    BufferedOutputStream(FileOutputStream(f), 1 shl 16).use { o ->
                        pwgSayfaKodla(s, g, y, kenar, yon, renkli, o)
                    }
                    f
                }
            }
        }
        val baslik = PwgBaslik(dpi, g, y, renkli, sayfalar.size * kopya)
        val gzip = "gzip" in oz.sikistirmalar
        return withContext(Dispatchers.IO) {
            var dosya = IsIstegi.pwgBirlestir(File(klasor, if (gzip) "is.pwg.gz" else "is.pwg"), baslik, parcalar, kopya, gzip)
            var istek = IsIstegi.yazdir(istemci, oz, isAdi, "image/pwg-raster", gzip, renkliIstek, null, tam = true)
            var yanit = gonderIlerlemeyle(istemci, istek, dosya, asama, 0, 100)
            if (!yanit.basarili && yanit.durum in IsIstegi.YENIDEN_DENE) {
                // Bazı yazıcılar ayarları ya da sıkıştırmayı beğenmez: sade haliyle bir kez daha dene.
                if (gzip) dosya = IsIstegi.pwgBirlestir(File(klasor, "is.pwg"), baslik, parcalar, kopya, false)
                istek = IsIstegi.yazdir(istemci, oz, isAdi, "image/pwg-raster", false, renkliIstek, null, tam = false)
                yanit = gonderIlerlemeyle(istemci, istek, dosya, asama, 0, 100)
            }
            sonucu(yanit)
        }
    }

    private fun pwgSayfaKodla(
        s: Sayfa, g: Int, y: Int, kenar: Float, yon: com.cikti.app.belge.YatayYon,
        renkli: Boolean, o: OutputStream,
    ) {
        val bp = if (renkli) 3 else 1
        val kodlayici = PwgSatirKodlayici(o, g, bp)
        val bantY = 256
        val bant = Bitmap.createBitmap(g, bantY, Bitmap.Config.ARGB_8888)
        val px = IntArray(g * bantY)
        val satir = ByteArray(g * bp)
        try {
            SayfaCizimi(s, g, y, kenar, yon).use { c ->
                var ust = 0
                while (ust < y) {
                    val h = minOf(bantY, y - ust)
                    c.bantCiz(bant, ust)
                    bant.getPixels(px, 0, g, 0, 0, g, h)
                    for (r in 0 until h) {
                        val bas = r * g
                        if (renkli) {
                            var j = 0
                            for (x in 0 until g) {
                                val p = px[bas + x]
                                satir[j++] = (p shr 16).toByte()
                                satir[j++] = (p shr 8).toByte()
                                satir[j++] = p.toByte()
                            }
                        } else {
                            for (x in 0 until g) {
                                val p = px[bas + x]
                                val k = (p shr 16) and 0xFF
                                val ye = (p shr 8) and 0xFF
                                val m = p and 0xFF
                                satir[x] = ((k * 77 + ye * 150 + m * 29) shr 8).toByte()
                            }
                        }
                        kodlayici.satir(satir)
                    }
                    ust += h
                }
            }
            kodlayici.bitir()
        } finally {
            bant.recycle()
        }
    }

    // ---------- Yedek yollar: PDF ya da JPEG kabul eden yazıcılar ----------

    private suspend fun pdfIle(
        istemci: IppIstemci, oz: YaziciOzellikleri, sayfalar: List<Sayfa>,
        kopya: Int, renkli: Boolean, isAdi: String, asama: (Asama) -> Unit,
    ): Sonuc {
        val f = File(klasor, "is.pdf")
        withContext(Cizim.dispatcher) {
            Cizim.kilit.withLock {
                val jpegler = sayfalar.mapIndexed { i, s ->
                    asama(Asama.Hazirlaniyor(i + 1, sayfalar.size))
                    TamSayfa.jpeg(s, 300, ayarlar)
                }
                BufferedOutputStream(FileOutputStream(f)).use { o ->
                    JpegPdfYazici(o, jpegler.size * kopya).use { pdf ->
                        repeat(kopya) { jpegler.forEach { j -> pdf.sayfaEkle(j.veri, j.genislik, j.yukseklik) } }
                    }
                }
            }
        }
        return withContext(Dispatchers.IO) {
            val istek = IsIstegi.yazdir(istemci, oz, isAdi, "application/pdf", false, renkli, "fit", tam = true)
            sonucu(gonderIlerlemeyle(istemci, istek, f, asama, 0, 100))
        }
    }

    private suspend fun jpegIle(
        istemci: IppIstemci, oz: YaziciOzellikleri, sayfalar: List<Sayfa>,
        kopya: Int, renkli: Boolean, isAdi: String, asama: (Asama) -> Unit,
    ): Sonuc {
        val dosyalar = withContext(Cizim.dispatcher) {
            Cizim.kilit.withLock {
                sayfalar.mapIndexed { i, s ->
                    asama(Asama.Hazirlaniyor(i + 1, sayfalar.size))
                    File(klasor, "s$i.jpg").also { it.writeBytes(TamSayfa.jpeg(s, 300, ayarlar).veri) }
                }
            }
        }
        return withContext(Dispatchers.IO) {
            val toplam = dosyalar.size * kopya
            var sira = 0
            repeat(kopya) {
                for (d in dosyalar) {
                    val istek = IsIstegi.yazdir(istemci, oz, isAdi, "image/jpeg", false, renkli, "fit", tam = true)
                    val y = gonderIlerlemeyle(istemci, istek, d, asama, sira * 100 / toplam, (sira + 1) * 100 / toplam)
                    if (!y.basarili) return@withContext sonucu(y)
                    sira++
                }
            }
            Sonuc.Basarili()
        }
    }

    // ---------- Ortak ----------

    private fun gonderIlerlemeyle(
        istemci: IppIstemci, istek: ByteArray, dosya: File,
        asama: (Asama) -> Unit, bas: Int, son: Int,
    ): IppYanit {
        var onceki = -1
        asama(Asama.Gonderiliyor(bas))
        return istemci.gonder(istek, dosya, { giden, toplam ->
            val y = bas + ((son - bas) * giden / toplam).toInt()
            if (y != onceki) {
                onceki = y
                asama(Asama.Gonderiliyor(y))
            }
        }, 300_000)
    }

    private fun sonucu(y: IppYanit): Sonuc =
        if (y.basarili) {
            Sonuc.Basarili()
        } else {
            val mesaj = if (y.durum == 0x0507) "Yazıcı meşgul. Biraz sonra tekrar dene."
            else "Yazıcı işi kabul etmedi (${IppCozucu.durumAdi(y.durum)})."
            Sonuc.Hata(mesaj, true)
        }

}

/** Bir sayfanın A4 dikey kâğıda yerleşmiş tam halinin JPEG'i. Cizim.kilit tutulurken çağrılmalı. */
object TamSayfa {
    class Jpeg(val veri: ByteArray, val genislik: Int, val yukseklik: Int)

    fun jpeg(s: Sayfa, dpi: Int, ayarlar: Ayarlar, kalite: Int = 88, gri: Boolean = false): Jpeg {
        val (g, y) = PwgBaslik.a4Piksel(dpi)
        val bmp = Bitmap.createBitmap(g, y, Bitmap.Config.ARGB_8888)
        try {
            SayfaCizimi(s, g, y, ayarlar.kenarMm * dpi / 25.4f, ayarlar.yatayYon).use { it.bantCiz(bmp, 0) }
            if (gri) griYap(bmp)
            val o = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, kalite, o)
            return Jpeg(o.toByteArray(), g, y)
        } finally {
            bmp.recycle()
        }
    }

    /** Siyah-beyaz istenince sayfayı griye çevirir (dosya da küçülür). */
    private fun griYap(bmp: Bitmap) {
        val g = bmp.width
        val bant = 128
        val px = IntArray(g * bant)
        var ust = 0
        while (ust < bmp.height) {
            val h = minOf(bant, bmp.height - ust)
            bmp.getPixels(px, 0, g, 0, ust, g, h)
            for (i in 0 until g * h) {
                val p = px[i]
                val l = (((p shr 16) and 0xFF) * 77 + ((p shr 8) and 0xFF) * 150 + (p and 0xFF) * 29) shr 8
                px[i] = (0xFF shl 24) or (l shl 16) or (l shl 8) or l
            }
            bmp.setPixels(px, 0, g, 0, ust, g, h)
            ust += h
        }
    }
}

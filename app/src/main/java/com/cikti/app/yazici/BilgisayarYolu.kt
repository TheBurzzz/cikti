package com.cikti.app.yazici

import android.content.Context
import com.cikti.app.Ayarlar
import com.cikti.app.belge.Cizim
import com.cikti.app.belge.Sayfa
import com.cikti.app.kopru.BilgisayarKanali
import com.cikti.app.kopru.NtfyHatasi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * İşi iş bilgisayarındaki Çıktı'ya şifreli olarak internetten (ntfy.sh) gönderir.
 * Sayfalar burada dikey A4'e oturtulup (yatay olanlar döndürülüp) JPEG olarak gider (siyah-beyazda gri);
 * bilgisayar onları olduğu gibi kâğıda basar. Telefonun yazıcının Wi-Fi'ına bağlı olması gerekmez.
 */
class BilgisayarYolu(private val context: Context, private val ayarlar: Ayarlar) {

    suspend fun yazdir(
        sayfalar: List<Sayfa>,
        kopya: Int,
        renkli: Boolean,
        isAdi: String,
        asama: (Yazdirici.Asama) -> Unit,
    ): Yazdirici.Sonuc {
        val anahtar = ayarlar.bilgisayar ?: return Yazdirici.Sonuc.Hata("Bilgisayar eşleştirilmedi.", false)
        return try {
            // Önce 200 dpi; çok büyükse 150 dpi. ntfy'ye dilimler halinde gider (ek başına 2 MB).
            var dpi = 200
            var jpegler = hazirla(sayfalar, dpi, 80, renkli, asama)
            if (jpegler.sumOf { it.size.toLong() } > HEDEF) {
                dpi = 150
                jpegler = hazirla(sayfalar, dpi, 70, renkli, asama)
            }
            if (jpegler.sumOf { it.size.toLong() } > SINIR) {
                return Yazdirici.Sonuc.Hata("Belge bilgisayara göndermek için çok büyük. Sayfaları ikiye bölerek dene.", false)
            }
            withContext(Dispatchers.IO) {
                val kanal = BilgisayarKanali(anahtar)
                val no = BilgisayarKanali.yeniNo()
                asama(Yazdirici.Asama.Gonderiliyor(0, bilgisayara = true))
                var onceki = -1
                val since = kanal.isGonder(no, isAdi, kopya, renkli, dpi, jpegler) { giden, toplam ->
                    val y = (giden * 100 / toplam).toInt()
                    if (y != onceki) {
                        onceki = y
                        asama(Yazdirici.Asama.Gonderiliyor(y, bilgisayara = true))
                    }
                }
                asama(Yazdirici.Asama.Bekleniyor)
                val baglam = currentCoroutineContext()
                // Bilgisayar (2.0+) işi yazıcıdan çıkana kadar izler: "basiliyor" → ("sorun" ↔ "devam") → son cevap.
                var yazicida = false
                var sonSorun = ""
                val c = kanal.cevaplariBekle(no, since, ILK_CEVAP_MS, IZLEME_MS, devam = { baglam.isActive }) { ara ->
                    yazicida = true
                    if (ara.durum == "sorun" && ara.sorun.isNotBlank()) sonSorun = ara.sorun
                    if (ara.bilgisayar.isNotBlank()) ayarlar.bilgisayarAdi = ara.bilgisayar
                    asama(
                        if (ara.durum == "sorun") Yazdirici.Asama.Sorun(ara.sorun, ara.bilgisayar)
                        else Yazdirici.Asama.Basiliyor(ara.sayfa, ara.bilgisayar),
                    )
                }
                when {
                    c == null && yazicida -> Yazdirici.Sonuc.Basarili(null, bilinmiyor = true, sorun = sonSorun)
                    c == null -> {
                        runCatching { kanal.iptal(no) }
                        Yazdirici.Sonuc.Hata("Bilgisayar cevap vermedi. Bilgisayar ve oradaki Çıktı açık mı? İş iptal edildi.", false)
                    }
                    c.durum == "yazdirildi" -> {
                        if (c.bilgisayar.isNotBlank()) ayarlar.bilgisayarAdi = c.bilgisayar
                        Yazdirici.Sonuc.Basarili(c)
                    }
                    c.durum == "yarim" -> Yazdirici.Sonuc.Yarim(c)
                    c.durum == "eski" -> Yazdirici.Sonuc.Hata("İş bilgisayara geç ulaştı, yazdırılmadı. Tekrar dene.", false)
                    else -> Yazdirici.Sonuc.Hata("Bilgisayar yazdıramadı: ${c.mesaj.ifBlank { c.durum }}", false)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: NtfyHatasi) {
            Yazdirici.Sonuc.Hata(
                if (e.sinir) "İnternet aktarım sınırı doldu (ntfy.sh). Bir süre sonra tekrar dene." else "Aktarım hatası (${e.message}).",
                false,
            )
        } catch (e: IOException) {
            Yazdirici.Sonuc.Hata("İnternete bağlanılamadı (${e.message}).", false)
        } catch (e: OutOfMemoryError) {
            Yazdirici.Sonuc.Hata("Telefonun belleği yetmedi.", false)
        } catch (e: Exception) {
            Yazdirici.Sonuc.Hata("Gönderilemedi (${e.message}).", false)
        }
    }

    private suspend fun hazirla(
        sayfalar: List<Sayfa>, dpi: Int, kalite: Int, renkli: Boolean, asama: (Yazdirici.Asama) -> Unit,
    ): List<ByteArray> = withContext(Cizim.dispatcher) {
        Cizim.kilit.withLock {
            sayfalar.mapIndexed { i, s ->
                asama(Yazdirici.Asama.Hazirlaniyor(i + 1, sayfalar.size))
                TamSayfa.jpeg(s, dpi, ayarlar, kalite, gri = !renkli).veri
            }
        }
    }

    companion object {
        /** Bilgisayarın işi aldığını söylemesi için beklenen süre. */
        private const val ILK_CEVAP_MS = 75_000L

        /** İş yazıcıdayken her haberden sonra bir sonrakini bekleme süresi (kâğıt koymak vb. için). */
        private const val IZLEME_MS = 10 * 60_000L

        /** Bunun üstündeyse daha düşük çözünürlükle yeniden hazırlanır. */
        private const val HEDEF = 6L * 1024 * 1024

        /** ntfy.sh ücretsiz kullanımda 3 saatte toplam 20 MB eke izin verir. */
        private const val SINIR = 16L * 1024 * 1024
    }
}

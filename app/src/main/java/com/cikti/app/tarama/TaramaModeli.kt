package com.cikti.app.tarama

import android.app.Activity
import android.app.Application
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cikti.app.Ayarlar
import com.cikti.app.belge.YatayYon
import com.cikti.app.kopru.BilgisayarKanali
import com.cikti.app.kopru.NtfyHatasi
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * Tara → müşteri/grup klasörüne PDF olarak kaydet → yazdır. Taramayı Google'ın tarayıcı ekranı yapar
 * (kenar bulma, kırpma, döndürme; galeriye kaydetmez). Kaydetme ve yazdırma bilgisayardaki Çıktı'da olur:
 * PDF'i OneDrive klasörüne koyar (OneDrive yükler) ve sayfaları A4'e sığdırıp basar.
 */
class TaramaModeli(
    private val app: Application,
    private val ayarlar: Ayarlar,
    private val kapsam: CoroutineScope,
    private val bilgisayarSurumu: () -> String?,
) {
    sealed interface Adim {
        data object Form : Adim
        data object Ad : Adim
        data object Gonderim : Adim
    }

    sealed interface KlasorDurumu {
        data object Bos : KlasorDurumu
        data object Aliniyor : KlasorDurumu
        data object Hazir : KlasorDurumu
        data class Hata(val mesaj: String) : KlasorDurumu
    }

    sealed interface Gonderim {
        data object Hazirlaniyor : Gonderim
        data class Gonderiliyor(val yuzde: Int) : Gonderim
        data object Bekleniyor : Gonderim
        data class Bitti(
            val kayit: String,
            val yazdir: Boolean,
            val yazdirildi: Boolean,
            val yazdirmaHata: String,
            val sayfa: Int,
        ) : Gonderim
        data class Hata(val mesaj: String, val saklandi: Boolean) : Gonderim
    }

    private val ana = Handler(Looper.getMainLooper())

    var adim by mutableStateOf<Adim>(Adim.Form)
        private set
    var musteri by mutableStateOf(ayarlar.sonMusteri)
    var grup by mutableStateOf(ayarlar.sonGrup)
    var klasorler by mutableStateOf(BilgisayarKanali.klasorListesiCoz(ayarlar.klasorListesi))
        private set
    var kok by mutableStateOf(ayarlar.klasorKoku)
        private set
    var klasorDurumu by mutableStateOf<KlasorDurumu>(KlasorDurumu.Bos)
        private set

    var sayfaSayisi by mutableIntStateOf(0)
        private set
    var ad by mutableStateOf("")
    var kopya by mutableIntStateOf(1)
    var yazdir by mutableStateOf(true)
    var gonderim by mutableStateOf<Gonderim>(Gonderim.Hazirlaniyor)
        private set
    var gonderilen by mutableStateOf<TaramaIsi?>(null)
        private set
    var bekleyenler by mutableStateOf(TaramaDeposu.liste(app))
        private set

    private var uriler: List<Uri> = emptyList()
    private var hazirlik: Deferred<List<ByteArray>>? = null
    private var gonderimIsi: Job? = null
    private var klasorIsi: Job? = null

    val musteriler: List<String> get() = klasorler.map { it.ad }

    /** Yazılan müşterinin (harf farkı gözetmeden) bilgisayardaki grup klasörleri. */
    val gruplar: List<String>
        get() {
            val k = TaramaSayfasi.katla(musteri)
            return klasorler.firstOrNull { TaramaSayfasi.katla(it.ad) == k }?.gruplar ?: emptyList()
        }

    val gonderiyor: Boolean get() = gonderimIsi?.isActive == true

    /** Tara ekranı açılınca. Gönderim sürüyorsa onu gösterir. */
    fun ac() {
        if (!gonderiyor && adim == Adim.Gonderim) adim = Adim.Form
        klasorleriYenile()
    }

    fun klasorleriYenile() {
        val a = ayarlar.bilgisayar ?: return
        if (klasorIsi?.isActive == true) return
        klasorIsi = kapsam.launch {
            klasorDurumu = KlasorDurumu.Aliniyor
            val s = withContext(Dispatchers.IO) { runCatching { BilgisayarKanali(a).klasorler() } }
            s.onSuccess { (k, liste) ->
                klasorler = liste
                kok = k
                ayarlar.klasorListesi = listeMetni(liste)
                ayarlar.klasorKoku = k
                klasorDurumu = KlasorDurumu.Hazir
            }.onFailure {
                klasorDurumu = KlasorDurumu.Hata(it.message ?: "Klasörler alınamadı")
            }
        }
    }

    fun tarayiciyiAc(activity: Activity, baslat: (IntentSenderRequest) -> Unit) {
        musteri = TaramaSayfasi.adTemizle(musteri)
        grup = TaramaSayfasi.adTemizle(grup)
        if (musteri.isEmpty() || grup.isEmpty()) return
        ayarlar.sonMusteri = musteri
        ayarlar.sonGrup = grup
        val secenek = GmsDocumentScannerOptions.Builder()
            .setGalleryImportAllowed(false)
            .setPageLimit(40)
            .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
            .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
            .build()
        val tarayici = GmsDocumentScanning.getClient(secenek)
        tarayici.getStartScanIntent(activity)
            .addOnSuccessListener { baslat(IntentSenderRequest.Builder(it).build()) }
            .addOnFailureListener {
                // Tarayıcı ilk kullanımda Google Play hizmetlerinden indirilir.
                runCatching {
                    ModuleInstall.getClient(activity).installModules(ModuleInstallRequest.newBuilder().addApi(tarayici).build())
                }
                Toast.makeText(app, "Tarayıcı hazırlanıyor, birkaç saniye sonra tekrar dene", Toast.LENGTH_LONG).show()
            }
    }

    /** Tarayıcı kapandı: sayfalar varsa arka planda hazırlanır, bu sırada PDF adı sorulur. */
    fun taramaBitti(sonuc: GmsDocumentScanningResult?) {
        val gelen = sonuc?.pages?.mapNotNull { it.imageUri }.orEmpty()
        if (gelen.isEmpty()) return
        uriler = gelen
        sayfaSayisi = gelen.size
        ad = ""
        kopya = 1
        yazdir = true
        hazirlik?.cancel()
        hazirlik = hazirla(200, 75)
        adim = Adim.Ad
    }

    private fun hazirla(dpi: Int, kalite: Int): Deferred<List<ByteArray>> {
        val u = uriler
        return kapsam.async(Dispatchers.Default) { u.map { TaramaSayfasi.hazirla(app, it, dpi, kalite) } }
    }

    /** Ad sorulurken vazgeçildi: forma dön. */
    fun vazgec() {
        hazirlik?.cancel()
        hazirlik = null
        sayfaSayisi = 0
        adim = Adim.Form
    }

    fun kaydetVeGonder() {
        val temiz = TaramaSayfasi.adTemizle(ad)
        val h = hazirlik
        if (temiz.isEmpty() || h == null || gonderiyor) return
        ad = temiz
        gonderimIsi = kapsam.launch {
            adim = Adim.Gonderim
            gonderim = Gonderim.Hazirlaniyor
            var sayfalar = try {
                h.await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                gonderim = Gonderim.Hata("Sayfalar hazırlanamadı (${e.message}).", false)
                return@launch
            }
            // ntfy.sh ücretsiz kullanımda 3 saatte 20 MB'a izin verir: çok büyükse daha düşük çözünürlük.
            if (sayfalar.sumOf { it.size.toLong() } > 10L * 1024 * 1024) {
                sayfalar = runCatching { hazirla(150, 65).await() }.getOrDefault(sayfalar)
            }
            val t = TaramaIsi(
                no = BilgisayarKanali.yeniNo(),
                musteri = musteri,
                grup = grup,
                ad = temiz,
                kopya = kopya,
                yazdir = yazdir,
                zaman = System.currentTimeMillis(),
                sayfaSayisi = sayfalar.size,
            )
            withContext(Dispatchers.IO) { TaramaDeposu.kaydet(app, t, sayfalar) }
            hazirlik = null
            bekleyenler = TaramaDeposu.liste(app)
            gonder(t, sayfalar)
        }
    }

    fun bekleyeniGonder(t: TaramaIsi) {
        if (gonderiyor) return
        gonderimIsi = kapsam.launch {
            adim = Adim.Gonderim
            gonderim = Gonderim.Hazirlaniyor
            val sayfalar = withContext(Dispatchers.IO) { runCatching { TaramaDeposu.sayfalar(app, t) }.getOrNull() }
            if (sayfalar == null) {
                gonderilen = t
                gonderim = Gonderim.Hata("Tarama telefonda okunamadı.", false)
                return@launch
            }
            gonder(t, sayfalar)
        }
    }

    fun bekleyeniSil(t: TaramaIsi) {
        TaramaDeposu.sil(app, t.no)
        bekleyenler = TaramaDeposu.liste(app)
    }

    /** Aynı müşteri ve grupla yeni tarama: forma döner. */
    fun yeniTarama() {
        if (gonderiyor) return
        sayfaSayisi = 0
        adim = Adim.Form
    }

    private suspend fun gonder(t: TaramaIsi, sayfalar: List<ByteArray>) {
        gonderilen = t
        val a = ayarlar.bilgisayar
        if (a == null) {
            gonderim = Gonderim.Hata("Önce bilgisayarla eşleştir (Yazıcı ekranı). Tarama telefonda saklandı.", true)
            return
        }
        val surum = bilgisayarSurumu()
        if (surum != null && surum.isNotBlank() && BilgisayarKanali.surumKarsilastir(surum, ESKI_OLMAYAN) < 0) {
            gonderim = Gonderim.Hata(
                "Bilgisayardaki Çıktı eski ($surum). Bilgisayarda Güncellemeye bak'a bas, sonra tekrar gönder. Tarama telefonda saklandı.",
                true,
            )
            return
        }
        val yon = if (ayarlar.yatayYon == YatayYon.SAGA) "saga" else "sola"
        val sonuc = withContext(Dispatchers.IO) {
            runCatching {
                val kanal = BilgisayarKanali(a)
                var onceki = -1
                val since = kanal.taramaGonder(
                    t.no, t.musteri, t.grup, t.ad, t.kopya, ayarlar.renkli, t.yazdir, yon, ayarlar.kenarMm, sayfalar,
                ) { giden, toplam ->
                    val y = (giden * 100 / toplam).toInt()
                    if (y != onceki) {
                        onceki = y
                        ana.post { gonderim = Gonderim.Gonderiliyor(y) }
                    }
                }
                ana.post { gonderim = Gonderim.Bekleniyor }
                val baglam = currentCoroutineContext()
                val c = kanal.cevapBekle(t.no, since, 90_000, devam = { baglam.isActive })
                if (c == null) runCatching { kanal.iptal(t.no) }
                c
            }
        }
        ana.removeCallbacksAndMessages(null)
        gonderim = sonuc.fold(
            onSuccess = { c ->
                when {
                    c == null -> Gonderim.Hata(
                        "Bilgisayar cevap vermedi. Bilgisayar ve oradaki Çıktı açık mı? Tarama telefonda saklandı, sonra tekrar gönderebilirsin.",
                        true,
                    )
                    c.kayit.isNotBlank() -> {
                        TaramaDeposu.sil(app, t.no)
                        klasorEkle(t.musteri, t.grup)
                        Gonderim.Bitti(c.kayit, t.yazdir, c.yazdirildi, c.yazdirmaHata, c.sayfa)
                    }
                    else -> Gonderim.Hata(
                        "Bilgisayar kaydedemedi: ${c.kayitHata.ifBlank { c.mesaj.ifBlank { c.durum } }}. Tarama telefonda saklandı.",
                        true,
                    )
                }
            },
            onFailure = { e ->
                val neden = when (e) {
                    is NtfyHatasi -> if (e.sinir) "İnternet aktarım sınırı doldu (ntfy.sh). Bir süre sonra tekrar gönder." else "Aktarım hatası (${e.message})."
                    is IOException -> "İnternete bağlanılamadı (${e.message})."
                    else -> "Gönderilemedi (${e.message})."
                }
                Gonderim.Hata("$neden Tarama telefonda saklandı.", true)
            },
        )
        bekleyenler = TaramaDeposu.liste(app)
    }

    /** Yeni açılan müşteri/grup klasörü önerilerde de çıksın. */
    private fun klasorEkle(m: String, g: String) {
        val km = TaramaSayfasi.katla(m)
        val kg = TaramaSayfasi.katla(g)
        val var_ = klasorler.firstOrNull { TaramaSayfasi.katla(it.ad) == km }
        val yeni = when {
            var_ == null -> klasorler + BilgisayarKanali.MusteriKlasoru(m, listOf(g))
            var_.gruplar.none { TaramaSayfasi.katla(it) == kg } ->
                klasorler.map { if (it === var_) it.copy(gruplar = (it.gruplar + g)) else it }
            else -> return
        }
        klasorler = yeni
        ayarlar.klasorListesi = listeMetni(yeni)
    }

    private fun listeMetni(liste: List<BilgisayarKanali.MusteriKlasoru>) =
        liste.joinToString("\n") { (listOf(it.ad) + it.gruplar).joinToString("\t") }

    companion object {
        /** Taramayı kaydedebilen ilk bilgisayar sürümü. */
        const val ESKI_OLMAYAN = "1.6"
    }
}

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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.cikti.app.Ayarlar
import com.cikti.app.belge.YatayYon
import com.cikti.app.kopru.Anahtarlar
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
import java.text.Collator
import java.util.Locale

/**
 * Tara: bir grubun modellerini sırayla tarayıp telefonda biriktirir, en sonda hepsini OneDrive'a yükler ve yazdırır.
 * Taramayı Google'ın tarayıcı ekranı yapar (galeriye kaydetmez). Kaydetme ve yazdırma bilgisayardaki Çıktı'da olur:
 * PDF'i OneDrive klasörüne koyar (OneDrive yükler) ve sayfaları A4'e sığdırıp basar.
 */
class TaramaModeli(
    private val app: Application,
    private val ayarlar: Ayarlar,
    private val kapsam: CoroutineScope,
    private val bilgisayarSurumu: () -> String?,
) {
    sealed interface Adim {
        /** Müşteri/grup, biriken modeller, "Model tara" ve "Yükle". */
        data object Liste : Adim

        /** Taramanın hemen ardından: sayfalar (tek dokunuşla döndürme) ve PDF adı. */
        data object Ad : Adim

        /** Biriken modeller yükleniyor / yüklendi. */
        data object Yukleme : Adim
    }

    sealed interface KlasorDurumu {
        data object Bos : KlasorDurumu
        data object Aliniyor : KlasorDurumu
        data object Hazir : KlasorDurumu
        data class Hata(val mesaj: String) : KlasorDurumu
    }

    /** Yüklemede bir modelin durumu. */
    sealed interface Durum {
        data object Sirada : Durum
        data class Gonderiliyor(val yuzde: Int) : Durum
        data object Bekleniyor : Durum
        data class Tamam(val kayit: String, val yazdir: Boolean, val yazdirildi: Boolean, val yazdirmaHata: String) : Durum
        data class Hata(val mesaj: String) : Durum
    }

    private val ana = Handler(Looper.getMainLooper())

    var adim by mutableStateOf<Adim>(Adim.Liste)
        private set
    var musteri by mutableStateOf(ayarlar.sonMusteri)

    /** Grup açılışta boş gelir; aynı grubun sonraki modelinde kalır. */
    var grup by mutableStateOf("")
    var klasorler by mutableStateOf(BilgisayarKanali.klasorListesiCoz(ayarlar.klasorListesi))
        private set
    var kok by mutableStateOf(ayarlar.klasorKoku)
        private set
    var klasorDurumu by mutableStateOf<KlasorDurumu>(KlasorDurumu.Bos)
        private set

    // Son tarama (Ad adımı)
    var sayfaSayisi by mutableIntStateOf(0)
        private set
    val kucukler = mutableStateListOf<ImageBitmap?>()
    val donusler = mutableStateListOf<Int>()
    var ad by mutableStateOf("")
    var ekleniyor by mutableStateOf(false)
        private set

    // Biriken modeller ve yükleme
    var bekleyenler by mutableStateOf(TaramaDeposu.liste(app))
        private set
    var yazdir by mutableStateOf(true)
    var kopya by mutableIntStateOf(1)
    val durumlar = mutableStateMapOf<String, Durum>()

    /** Yüklemede gösterilen modeller (yüklenenler listeden silindikten sonra da görünsün). */
    var yuklenenler by mutableStateOf<List<TaramaIsi>>(emptyList())
        private set

    private var uriler: List<Uri> = emptyList()
    private var hazirlik: Deferred<List<ByteArray>>? = null
    private var yuklemeIsi: Job? = null
    private var klasorIsi: Job? = null

    val yukleniyor: Boolean get() = yuklemeIsi?.isActive == true

    /** Seçilecek müşteriler: en çok kullanılanlar en üstte, kalanlar alfabetik. */
    val musteriler: List<String>
        get() {
            val tumu = klasorler.map { it.ad }
            val ust = EN_COK_KULLANILAN.mapNotNull { f -> tumu.firstOrNull { TaramaSayfasi.katla(it) == TaramaSayfasi.katla(f) } }
            val siralama = Collator.getInstance(Locale("tr", "TR")).apply { strength = Collator.SECONDARY }
            return ust + tumu.filter { it !in ust }.sortedWith(siralama)
        }

    /** Listenin başındaki sık kullanılan müşteri sayısı (arada çizgi çekmek için). */
    val sikKullanilanSayisi: Int
        get() = EN_COK_KULLANILAN.count { f -> klasorler.any { TaramaSayfasi.katla(it.ad) == TaramaSayfasi.katla(f) } }

    /** Seçili müşterinin (harf farkı gözetmeden) bilgisayardaki grup klasörleri. */
    val gruplar: List<String>
        get() {
            val k = TaramaSayfasi.katla(musteri)
            return klasorler.firstOrNull { TaramaSayfasi.katla(it.ad) == k }?.gruplar ?: emptyList()
        }

    /**
     * Tara ekranı açılınca. Bekleyen model varsa kaldığı müşteri/grupla sürer; yoksa grup boş gelir.
     * Yükleme sürüyorsa onu gösterir.
     */
    fun ac() {
        if (!yukleniyor && adim == Adim.Yukleme) yuklemeyiKapat()
        if (adim == Adim.Liste) {
            val son = bekleyenler.lastOrNull()
            if (son != null) {
                musteri = son.musteri
                grup = son.grup
            } else {
                grup = ""
            }
        }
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
        grup = TaramaSayfasi.adTemizle(grup)
        if (musteri.isBlank() || grup.isEmpty()) return
        ayarlar.sonMusteri = musteri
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

    /** Tarayıcı kapandı: sayfalar arka planda hazırlanır, bu sırada sayfalar gösterilip ad sorulur. */
    fun taramaBitti(sonuc: GmsDocumentScanningResult?) {
        val gelen = sonuc?.pages?.mapNotNull { it.imageUri }.orEmpty()
        if (gelen.isEmpty()) return
        uriler = gelen
        sayfaSayisi = gelen.size
        ad = ""
        donusler.clear()
        donusler.addAll(List(gelen.size) { 0 })
        kucukler.clear()
        kucukler.addAll(List(gelen.size) { null })
        hazirlik?.cancel()
        hazirlik = hazirla(200, 75)
        adim = Adim.Ad
        kapsam.launch {
            gelen.forEachIndexed { i, u ->
                val b = withContext(Dispatchers.IO) { TaramaSayfasi.kucukResim(app, u) }
                if (uriler === gelen && i < kucukler.size) kucukler[i] = b?.asImageBitmap()
            }
        }
    }

    private fun hazirla(dpi: Int, kalite: Int): Deferred<List<ByteArray>> {
        val u = uriler
        return kapsam.async(Dispatchers.Default) { u.map { TaramaSayfasi.hazirla(app, it, dpi, kalite) } }
    }

    /** Sayfayı saat yönünde 90° döndürür. */
    fun dondur(i: Int) {
        if (i in donusler.indices) donusler[i] = (donusler[i] + 90) % 360
    }

    /** Ad sorulurken vazgeçildi: taranan sayfalar atılır. */
    fun vazgec() {
        hazirlik?.cancel()
        hazirlik = null
        sayfaSayisi = 0
        kucukler.clear()
        donusler.clear()
        adim = Adim.Liste
    }

    /** Son taramayı adıyla listeye ekler (telefonda saklanır; yükleme en sonda). */
    fun listeyeEkle() {
        val temiz = TaramaSayfasi.adTemizle(ad)
        val h = hazirlik
        if (temiz.isEmpty() || h == null || ekleniyor) return
        ekleniyor = true
        kapsam.launch {
            try {
                var sayfalar = h.await()
                // ntfy.sh ücretsiz kullanımda 3 saatte 20 MB'a izin verir: çok büyükse daha düşük çözünürlük.
                if (sayfalar.sumOf { it.size.toLong() } > 8L * 1024 * 1024) {
                    sayfalar = runCatching { hazirla(150, 65).await() }.getOrDefault(sayfalar)
                }
                val donus = donusler.toList()
                sayfalar = withContext(Dispatchers.Default) {
                    sayfalar.mapIndexed { i, s -> TaramaSayfasi.dondur(s, donus.getOrElse(i) { 0 }) }
                }
                val t = TaramaIsi(
                    no = BilgisayarKanali.yeniNo(),
                    musteri = musteri,
                    grup = grup,
                    ad = temiz,
                    kopya = 1,
                    yazdir = true,
                    zaman = System.currentTimeMillis(),
                    sayfaSayisi = sayfalar.size,
                )
                withContext(Dispatchers.IO) { TaramaDeposu.kaydet(app, t, sayfalar) }
                bekleyenler = TaramaDeposu.liste(app)
                hazirlik = null
                sayfaSayisi = 0
                kucukler.clear()
                donusler.clear()
                adim = Adim.Liste
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Toast.makeText(app, "Sayfalar hazırlanamadı (${e.message})", Toast.LENGTH_LONG).show()
            } finally {
                ekleniyor = false
            }
        }
    }

    fun yenidenAdlandir(t: TaramaIsi, yeniAd: String) {
        val temiz = TaramaSayfasi.adTemizle(yeniAd)
        if (temiz.isEmpty()) return
        TaramaDeposu.guncelle(app, t.copy(ad = temiz))
        bekleyenler = TaramaDeposu.liste(app)
    }

    fun sil(t: TaramaIsi) {
        TaramaDeposu.sil(app, t.no)
        bekleyenler = TaramaDeposu.liste(app)
    }

    /** Biriken bütün modelleri sırayla OneDrive'a yükler ve (seçiliyse) yazdırır. */
    fun yukle() {
        if (yukleniyor) return
        val liste = TaramaDeposu.liste(app)
        if (liste.isEmpty()) return
        yuklenenler = liste
        durumlar.clear()
        liste.forEach { durumlar[it.no] = Durum.Sirada }
        adim = Adim.Yukleme
        val kopyaSayisi = kopya
        val yazdirilsin = yazdir
        yuklemeIsi = kapsam.launch {
            val a = ayarlar.bilgisayar
            val surum = bilgisayarSurumu()
            val engel = when {
                a == null -> "Önce bilgisayarla eşleştir (Yazıcı ekranı)."
                surum != null && surum.isNotBlank() && BilgisayarKanali.surumKarsilastir(surum, ESKI_OLMAYAN) < 0 ->
                    "Bilgisayardaki Çıktı eski ($surum). Bilgisayarda Güncellemeye bak'a bas, sonra tekrar yükle."
                else -> null
            }
            if (engel != null || a == null) {
                liste.forEach { durumlar[it.no] = Durum.Hata(engel ?: "") }
                return@launch
            }
            for ((i, t) in liste.withIndex()) {
                val (d, durdur) = birini(a, t.copy(kopya = kopyaSayisi, yazdir = yazdirilsin))
                durumlar[t.no] = d
                if (d is Durum.Tamam) {
                    TaramaDeposu.sil(app, t.no)
                    klasorEkle(t.musteri, t.grup)
                }
                bekleyenler = TaramaDeposu.liste(app)
                if (durdur) {
                    // Bilgisayar cevap vermiyor ya da internet/aktarım sınırı: kalanları boşuna deneme.
                    liste.drop(i + 1).forEach { durumlar[it.no] = Durum.Hata("Yüklenmedi; telefonda bekliyor.") }
                    break
                }
            }
        }
    }

    /** Bir modeli gönderir, cevabı bekler. İkinci değer: kalanları denemenin anlamı yok (bağlantı sorunu). */
    private suspend fun birini(a: Anahtarlar, t: TaramaIsi): Pair<Durum, Boolean> {
        val sayfalar = withContext(Dispatchers.IO) { runCatching { TaramaDeposu.sayfalar(app, t) }.getOrNull() }
            ?: return Durum.Hata("Tarama telefonda okunamadı.") to false
        val yon = if (ayarlar.yatayYon == YatayYon.SAGA) "saga" else "sola"
        val sonuc = withContext(Dispatchers.IO) {
            runCatching {
                val kanal = BilgisayarKanali(a)
                var onceki = -1
                ana.post { durumlar[t.no] = Durum.Gonderiliyor(0) }
                val since = kanal.taramaGonder(
                    t.no, t.musteri, t.grup, t.ad, t.kopya, ayarlar.renkli, t.yazdir, yon, ayarlar.kenarMm, sayfalar,
                ) { giden, toplam ->
                    val y = (giden * 100 / toplam).toInt()
                    if (y != onceki) {
                        onceki = y
                        ana.post { durumlar[t.no] = Durum.Gonderiliyor(y) }
                    }
                }
                ana.post { durumlar[t.no] = Durum.Bekleniyor }
                val baglam = currentCoroutineContext()
                val c = kanal.cevapBekle(t.no, since, 90_000, devam = { baglam.isActive })
                if (c == null) runCatching { kanal.iptal(t.no) }
                c
            }
        }
        ana.removeCallbacksAndMessages(null)
        return sonuc.fold(
            onSuccess = { c ->
                when {
                    c == null -> Durum.Hata("Bilgisayar cevap vermedi. Bilgisayar ve oradaki Çıktı açık mı? Telefonda bekliyor.") to true
                    c.kayit.isNotBlank() -> Durum.Tamam(c.kayit, t.yazdir, c.yazdirildi, c.yazdirmaHata) to false
                    else -> Durum.Hata("Kaydedilemedi: ${c.kayitHata.ifBlank { c.mesaj.ifBlank { c.durum } }}. Telefonda bekliyor.") to false
                }
            },
            onFailure = { e ->
                val mesaj = when (e) {
                    is NtfyHatasi -> if (e.sinir) "İnternet aktarım sınırı doldu (ntfy.sh). Bir süre sonra tekrar yükle." else "Aktarım hatası (${e.message})."
                    is IOException -> "İnternete bağlanılamadı (${e.message})."
                    else -> "Gönderilemedi (${e.message})."
                }
                Durum.Hata("$mesaj Telefonda bekliyor.") to true
            },
        )
    }

    /** Yükleme ekranından çık: listeye dön (yüklenemeyenler listede kalır). */
    fun yuklemeyiKapat() {
        if (yukleniyor) return
        durumlar.clear()
        yuklenenler = emptyList()
        adim = Adim.Liste
    }

    /** Hepsi yüklendi, başka grup taranacak: grup boşalır. */
    fun yeniGrup() {
        yuklemeyiKapat()
        grup = ""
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

        /** Müşteri listesinde en üstte, bu sırayla (kullanıcı istedi). */
        val EN_COK_KULLANILAN = listOf("SORGENFRI", "LYKKA", "DEERBERG")
    }
}

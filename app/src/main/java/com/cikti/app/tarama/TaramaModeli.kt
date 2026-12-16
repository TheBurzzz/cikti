package com.cikti.app.tarama

import android.app.Activity
import android.app.Application
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.cikti.app.Ayarlar
import com.cikti.app.belge.YatayYon
import com.cikti.app.kopru.Anahtarlar
import com.cikti.app.kopru.BilgisayarKanali
import com.cikti.app.kopru.NtfyHatasi
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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
    var klasorler by mutableStateOf(
        BilgisayarKanali.bilgileriEkle(
            BilgisayarKanali.klasorListesiCoz(ayarlar.klasorListesi),
            BilgisayarKanali.klasorBilgileriCoz(ayarlar.klasorBilgileri),
        ),
    )
        private set
    var kok by mutableStateOf(ayarlar.klasorKoku)
        private set
    var klasorDurumu by mutableStateOf<KlasorDurumu>(KlasorDurumu.Bos)
        private set

    /** Son tarama (Ad adımı): sayfalar ve dönüşleri. */
    val son = TaranmisSayfalar(app, kapsam)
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
        get() = musteriKlasoru()?.gruplar ?: emptyList()

    private fun musteriKlasoru(): BilgisayarKanali.MusteriKlasoru? {
        val k = TaramaSayfasi.katla(musteri)
        return klasorler.firstOrNull { TaramaSayfasi.katla(it.ad) == k }
    }

    // ---------------- Aynı adlı grup klasörü ----------------

    /** Var olan (ya da yeni) klasöre koymak için seçilen "müşteri|grup" (katlanmış). */
    private var onayliGrup by mutableStateOf("")

    private fun grupAnahtari(m: String, g: String) = TaramaSayfasi.katla(m) + "|" + TaramaSayfasi.katla(g.trim())

    /** Yazılan grupla aynı gruba ait görünen klasörler ("SIRENA" → SIRENA, SIRENA2, SIRENA 3). */
    val benzerGruplar: List<String>
        get() = if (grup.isBlank()) emptyList() else GrupAdi.benzerler(grup, gruplar)

    /**
     * Yazılan adla klasör (ya da aynı grubun numaralı/tarihli klasörü) var ve taranacakların nereye konacağı henüz
     * seçilmedi: taramadan önce sorulur. Bu grupta bekleyen model varsa seçilmiş sayılır.
     */
    val grupSecimiGerekli: Boolean
        get() {
            if (musteri.isBlank() || grup.isBlank() || benzerGruplar.isEmpty()) return false
            val k = grupAnahtari(musteri, grup)
            return onayliGrup != k && bekleyenler.none { grupAnahtari(it.musteri, it.grup) == k }
        }

    /** Yazılan ad zaten varsa sıradaki numaralı ad ("SIRENA 4"), yoksa yazılan ad. */
    val yeniGrupAdi: String get() = GrupAdi.yeniAd(grup, gruplar)

    /** Yazılan ad tam olarak var olan bir klasör mü. */
    val grupVar: Boolean get() = GrupAdi.var_(grup, gruplar)

    /** Taranacakların konacağı grup klasörü seçildi (var olan ya da yeni). */
    fun grupSec(ad: String) {
        grup = ad
        onayliGrup = grupAnahtari(musteri, ad)
    }

    /** Grup klasörünün içeriği (bilgisayardan geldiyse). */
    fun grupBilgisi(ad: String): BilgisayarKanali.GrupBilgisi? = musteriKlasoru()?.bilgiler?.get(ad)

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
                ayarlar.klasorBilgileri = BilgisayarKanali.klasorBilgileriMetni(liste)
                ayarlar.klasorKoku = k
                klasorDurumu = KlasorDurumu.Hazir
            }.onFailure {
                klasorDurumu = KlasorDurumu.Hata(it.message ?: "Klasörler alınamadı")
            }
        }
    }

    fun tarayiciyiAc(activity: Activity, baslat: (IntentSenderRequest) -> Unit) {
        val onceki = grupAnahtari(musteri, grup)
        grup = TaramaSayfasi.adTemizle(grup)
        if (onayliGrup == onceki) onayliGrup = grupAnahtari(musteri, grup)
        if (musteri.isBlank() || grup.isEmpty() || grupSecimiGerekli) return
        ayarlar.sonMusteri = musteri
        Tarayici.ac(activity, baslat)
    }

    /** Tarayıcı kapandı: sayfalar arka planda hazırlanır, bu sırada sayfalar gösterilip ad sorulur. */
    fun taramaBitti(sonuc: GmsDocumentScanningResult?) {
        if (!son.al(sonuc, 200, 75)) return
        ad = ""
        adim = Adim.Ad
    }

    /** Ad sorulurken vazgeçildi: taranan sayfalar atılır. */
    fun vazgec() {
        son.temizle()
        adim = Adim.Liste
    }

    /** Son taramayı adıyla listeye ekler (telefonda saklanır; yükleme en sonda). */
    fun listeyeEkle() {
        val temiz = TaramaSayfasi.adTemizle(ad)
        if (temiz.isEmpty() || son.bos || ekleniyor) return
        ekleniyor = true
        kapsam.launch {
            try {
                // ntfy.sh ücretsiz kullanımda 3 saatte 20 MB'a izin verir: çok büyükse daha düşük çözünürlük.
                val sayfalar = son.jpegler(sinir = 8L * 1024 * 1024)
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
                son.temizle()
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

    /** Yüklenen PDF'in klasörü önerilerde ve "bu adla klasör var" uyarısında da görünsün (PDF sayısı, bugünün tarihi). */
    private fun klasorEkle(m: String, g: String) {
        val km = TaramaSayfasi.katla(m)
        val kg = TaramaSayfasi.katla(g)
        val bugun = java.text.SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(java.util.Date())
        val var_ = klasorler.firstOrNull { TaramaSayfasi.katla(it.ad) == km }
        val yeni = if (var_ == null) {
            klasorler + BilgisayarKanali.MusteriKlasoru(m, listOf(g), mapOf(g to BilgisayarKanali.GrupBilgisi(1, bugun)))
        } else {
            val ad = var_.gruplar.firstOrNull { TaramaSayfasi.katla(it) == kg } ?: g
            val eski = var_.bilgiler[ad]
            val m2 = var_.copy(
                gruplar = if (ad in var_.gruplar) var_.gruplar else var_.gruplar + ad,
                bilgiler = var_.bilgiler + (ad to BilgisayarKanali.GrupBilgisi((eski?.pdf ?: 0) + 1, bugun)),
            )
            klasorler.map { if (it === var_) m2 else it }
        }
        klasorler = yeni
        ayarlar.klasorListesi = listeMetni(yeni)
        ayarlar.klasorBilgileri = BilgisayarKanali.klasorBilgileriMetni(yeni)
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

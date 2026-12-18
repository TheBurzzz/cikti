package com.cikti.app

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cikti.app.belge.BelgeYukleyici
import com.cikti.app.belge.Cizim
import com.cikti.app.belge.Sayfa
import com.cikti.app.belge.SayfaCizimi
import com.cikti.app.belge.YatayYon
import com.cikti.app.belge.YuklenenBelge
import com.cikti.app.guncelleme.Guncelleme
import com.cikti.app.guncelleme.GuncellemeBilgisi
import com.cikti.app.kopru.Anahtarlar
import com.cikti.app.kopru.BilgisayarKanali
import com.cikti.app.tarama.TaraYazdir
import com.cikti.app.tarama.TaramaModeli
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScanner
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import com.cikti.app.yazici.BulunanYazici
import com.cikti.app.yazici.IppIstemci
import com.cikti.app.yazici.SistemYazdirma
import com.cikti.app.yazici.Yazdirici
import com.cikti.app.yazici.YaziciAgi
import com.cikti.app.yazici.YaziciBulucu
import com.cikti.app.yazici.YaziciOzellikleri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

sealed interface Ekran {
    data object Ana : Ekran
    data object Onizleme : Ekran
    data object Yazici : Ekran
    data object Ayarlar : Ekran
    data object Tarama : Ekran
    data object TaraYazdir : Ekran
}

/** Sayfaları yazdıran ekranlar (yazıcı seçildikten sonra bunlara dönülür). */
private fun Ekran?.yazdirmaEkrani(): Boolean = this == Ekran.Onizleme || this == Ekran.TaraYazdir

data class SayfaDurumu(val sayfa: Sayfa, val secili: Boolean = true, val onizleme: ImageBitmap? = null)

sealed interface YazdirmaDurumu {
    data object Bos : YazdirmaDurumu
    data class Hazirlaniyor(val sayfa: Int, val toplam: Int) : YazdirmaDurumu
    data class Gonderiliyor(val yuzde: Int, val bilgisayara: Boolean = false) : YazdirmaDurumu
    data object Bekleniyor : YazdirmaDurumu
    /** Bilgisayar işi yazıcıya verdi, kâğıda çıkıyor. */
    data class Basiliyor(val sayfa: Int, val bilgisayar: String) : YazdirmaDurumu
    /** Yazıcıda sorun var ([kod]: "kagit-bitti", "kagit-sikisti"…); düzelince iş sürer. */
    data class Sorun(val kod: String, val bilgisayar: String) : YazdirmaDurumu
    /**
     * [sorun]: iş bitti ama arada yazıcıda sorun oldu (eksik sayfa olabilir). [bilinmiyor]: iş yazıcıya verildi,
     * bitti haberi beklenmedi.
     */
    data class Basarili(
        val sayfaSayisi: Int,
        val bilgisayar: String? = null,
        val sorun: String = "",
        val bilinmiyor: Boolean = false,
    ) : YazdirmaDurumu
    /** İş bitmeden iptal edildi: [basilan] / [toplam] kâğıt (kopyalar dahil). */
    data class Yarim(val basilan: Int, val toplam: Int, val bilgisayar: String, val sorun: String) : YazdirmaDurumu
    data class Hata(val mesaj: String, val yedekOner: Boolean) : YazdirmaDurumu
}

/** Son yazdırılan iş: belgedeki sayfa sıraları (0'dan) ve kopya sayısı (eksik sayfaları bulmak için). */
data class SonIs(val indeksler: List<Int>, val kopya: Int)

sealed interface BilgisayarDurumu {
    data object Eslesmedi : BilgisayarDurumu
    data object Bilinmiyor : BilgisayarDurumu
    data object Kontrol : BilgisayarDurumu
    data class Hazir(val ad: String, val yazici: String, val yaziciVar: Boolean) : BilgisayarDurumu
    data object CevapYok : BilgisayarDurumu
}

sealed interface YaziciDurumu {
    data object Bilinmiyor : YaziciDurumu
    data object Kontrol : YaziciDurumu
    data class Hazir(val sorun: String?) : YaziciDurumu
    data class Ulasilamadi(val neden: String, val wifiYok: Boolean) : YaziciDurumu
}

class AnaModel(uygulama: Application) : AndroidViewModel(uygulama) {
    private val app get() = getApplication<Application>()
    private val ana = Handler(Looper.getMainLooper())
    val ayarlar = Ayarlar(uygulama)

    var ekran by mutableStateOf<Ekran>(Ekran.Ana)
        private set
    private val gecmis = ArrayDeque<Ekran>()
    var paylasimdan by mutableStateOf(false)
        private set

    fun git(e: Ekran) {
        if (e == ekran) return
        gecmis.addLast(ekran)
        ekran = e
    }

    fun geri() {
        when (ekran) {
            Ekran.Ana -> Unit
            Ekran.Onizleme -> belgeyiKapat()
            Ekran.TaraYazdir -> taraYazdirKapat()
            else -> ekran = gecmis.removeLastOrNull() ?: Ekran.Ana
        }
    }

    // Belge
    var belgeAdi by mutableStateOf("")
        private set
    val sayfalar = mutableStateListOf<SayfaDurumu>()
    var yukleniyor by mutableStateOf(false)
        private set
    var belgeHatasi by mutableStateOf<String?>(null)
        private set
    var kopya by mutableIntStateOf(1)
    var renkli by mutableStateOf(ayarlar.renkli)
    var yazdirma by mutableStateOf<YazdirmaDurumu>(YazdirmaDurumu.Bos)

    // Yazıcı
    var yazici by mutableStateOf(ayarlar.yazici)
        private set
    var yaziciDurumu by mutableStateOf<YaziciDurumu>(YaziciDurumu.Bilinmiyor)
        private set
    val bulunanlar = mutableStateListOf<BulunanYazici>()
    var araniyor by mutableStateOf(false)
        private set

    // İş bilgisayarı (bilgisayardaki Çıktı)
    var bilgisayarDurumu by mutableStateOf<BilgisayarDurumu>(
        if (ayarlar.bilgisayar != null) BilgisayarDurumu.Bilinmiyor else BilgisayarDurumu.Eslesmedi,
    )
        private set
    val bilgisayarEslesti: Boolean get() = bilgisayarDurumu != BilgisayarDurumu.Eslesmedi
    val bilgisayarAdi: String? get() = ayarlar.bilgisayarAdi

    /** Bilgisayardaki Çıktı'nın sürümü (son yoklamadan); taramayı kaydedebilmesi için 1.6 ya da yenisi gerekir. */
    var bilgisayarSurumu: String? = null
        private set
    private var yoklamaIsi: Job? = null

    /** Tara → OneDrive'a kaydet → yazdır. */
    val tarama = TaramaModeli(uygulama, ayarlar, viewModelScope) { bilgisayarSurumu }

    /** Tara ve yazdır: kaydetmeden, sadece kâğıda. */
    val taraYazdir = TaraYazdir(uygulama, viewModelScope)
    private var sonYoklama = 0L

    // Ayarlar
    var yatayYon by mutableStateOf(ayarlar.yatayYon)
        private set
    var kenarMm by mutableFloatStateOf(ayarlar.kenarMm)
        private set

    // Güncelleme
    var guncelleme by mutableStateOf<GuncellemeBilgisi?>(null)
        private set
    var guncellemeIndiriliyor by mutableStateOf<Int?>(null)
        private set

    private var belge: YuklenenBelge? = null
    private var onizlemeIsi: Job? = null
    private var yazdirmaIsi: Job? = null
    private var kontrolIsi: Job? = null

    init {
        guncellemeDenetle(sessiz = true)
        // Önceki açılıştan kalmış taranmış sayfa dosyaları.
        viewModelScope.launch(Cizim.dispatcher) { Cizim.kilit.withLock { taraYazdir.dosyalariSil() } }
    }

    // ---------------- Belge ----------------

    fun belgeAc(uriler: List<Uri>, paylasim: Boolean) {
        paylasimdan = paylasim
        gecmis.clear()
        if (!paylasim) gecmis.addLast(Ekran.Ana)
        ekran = Ekran.Onizleme
        yukleniyor = true
        belgeHatasi = null
        yazdirma = YazdirmaDurumu.Bos
        kopya = 1
        renkli = ayarlar.renkli
        sayfalar.clear()
        onizlemeIsi?.cancel()
        viewModelScope.launch {
            try {
                val yeni = withContext(Cizim.dispatcher) {
                    Cizim.kilit.withLock {
                        belge?.kapat()
                        belge = null
                        BelgeYukleyici.yukle(app, uriler)
                    }
                }
                belge = yeni
                belgeAdi = yeni.ad
                sayfalar.addAll(yeni.sayfalar.map { SayfaDurumu(it) })
                yukleniyor = false
                onizlemeleriUret()
                durumlariKontrolEt()
            } catch (e: Exception) {
                yukleniyor = false
                belgeHatasi = e.message ?: "Dosya açılamadı"
            }
        }
    }

    fun sayfaDegistir(i: Int) {
        val s = sayfalar.getOrNull(i) ?: return
        sayfalar[i] = s.copy(secili = !s.secili)
    }

    val seciliSayisi: Int get() = sayfalar.count { it.secili }

    private fun onizlemeleriUret() {
        onizlemeIsi?.cancel()
        val liste = sayfalar.map { it.sayfa }
        val yon = yatayYon
        val kenar = kenarMm
        onizlemeIsi = viewModelScope.launch {
            val g = 360
            val y = (g * 297f / 210f).roundToInt()
            val kenarPx = kenar / 210f * g
            liste.forEachIndexed { i, sayfa ->
                val bmp = withContext(Cizim.dispatcher) {
                    Cizim.kilit.withLock {
                        runCatching {
                            SayfaCizimi(sayfa, g, y, kenarPx, yon).use { c ->
                                Bitmap.createBitmap(g, y, Bitmap.Config.ARGB_8888).also { c.bantCiz(it, 0) }
                            }
                        }.getOrNull()
                    }
                } ?: return@forEachIndexed
                val mevcut = sayfalar.getOrNull(i)
                if (mevcut != null && mevcut.sayfa === sayfa) sayfalar[i] = mevcut.copy(onizleme = bmp.asImageBitmap())
            }
        }
    }

    /** Sayfa seçimi için: önizlemesi olmayan sayfalar (ör. Tara ve yazdır'da) varsa üretilir. */
    fun onizlemeleriHazirla() {
        if (onizlemeIsi?.isActive != true && sayfalar.any { it.onizleme == null }) onizlemeleriUret()
    }

    fun belgeyiKapat() {
        yazdirmaIsi?.cancel()
        onizlemeIsi?.cancel()
        sayfalar.clear()
        belgeAdi = ""
        belgeHatasi = null
        yazdirma = YazdirmaDurumu.Bos
        sonIs = null
        gecmis.clear()
        ekran = Ekran.Ana
        paylasimdan = false
        viewModelScope.launch(Cizim.dispatcher) {
            Cizim.kilit.withLock {
                belge?.kapat()
                belge = null
            }
        }
    }

    // ---------------- Yazdırma ----------------

    fun yazdir() {
        val indeksler = sayfalar.indices.filter { sayfalar[it].secili }
        val secili = indeksler.map { sayfalar[it].sayfa }
        if (secili.isEmpty() || yazdirmaIsi?.isActive == true) return
        if (ayarlar.yazici == null && ayarlar.bilgisayar == null) {
            git(Ekran.Yazici)
            return
        }
        ayarlar.renkli = renkli
        val adet = kopya
        sonIs = SonIs(indeksler, adet)
        yazdirmaIsi = viewModelScope.launch { yazdirIc(secili, adet) }
    }

    /** Son iş: yarım kalınca ya da arada sorun olunca eksik sayfaları seçip yeniden yazdırmak için. */
    var sonIs by mutableStateOf<SonIs?>(null)
        private set

    /** Yarım kalan işte basılmamış görünen sayfalar (belgedeki sıralar); basılan sayısı kopyalar dahildir. */
    fun kalanSayfalar(basilan: Int): List<Int> {
        val s = sonIs ?: return emptyList()
        val n = s.indeksler.size
        if (n == 0) return emptyList()
        return (basilan.coerceAtLeast(0) until n * s.kopya).map { s.indeksler[it % n] }.distinct().sorted()
    }

    /** Son işin seçilen sayfalarını (belgedeki sıralar) birer kopya yeniden yazdırır. */
    fun tekrarYazdir(indeksler: List<Int>) {
        if (indeksler.isEmpty() || yazdirmaIsi?.isActive == true) return
        val secili = indeksler.sorted().mapNotNull { sayfalar.getOrNull(it)?.sayfa }
        if (secili.isEmpty()) return
        sonIs = SonIs(indeksler.sorted(), 1)
        yazdirmaIsi = viewModelScope.launch { yazdirIc(secili, 1) }
    }

    /** Seçili sayfaları yazdırır (yazıcıya doğrudan ya da bilgisayar üzerinden); durumu [yazdirma]'ya yazar. */
    private suspend fun yazdirIc(secili: List<Sayfa>, adet: Int) {
        yazdirma = YazdirmaDurumu.Hazirlaniyor(0, secili.size)
        val sonuc = Yazdirici(app, ayarlar).yazdir(secili, adet, renkli, belgeAdi.ifBlank { "Çıktı" }) { a ->
            val d = when (a) {
                is Yazdirici.Asama.Hazirlaniyor -> YazdirmaDurumu.Hazirlaniyor(a.sayfa, a.toplam)
                is Yazdirici.Asama.Gonderiliyor -> YazdirmaDurumu.Gonderiliyor(a.yuzde, a.bilgisayara)
                Yazdirici.Asama.Bekleniyor -> YazdirmaDurumu.Bekleniyor
                is Yazdirici.Asama.Basiliyor -> YazdirmaDurumu.Basiliyor(a.sayfa, a.bilgisayar.ifBlank { "bilgisayar" })
                is Yazdirici.Asama.Sorun -> YazdirmaDurumu.Sorun(a.kod, a.bilgisayar.ifBlank { "bilgisayar" })
            }
            ana.post { if (yazdirmaIsi?.isActive == true) yazdirma = d }
        }
        yazici = ayarlar.yazici
        yazdirma = when (sonuc) {
            is Yazdirici.Sonuc.Basarili -> {
                val c = sonuc.bilgisayar
                when {
                    c != null -> {
                        sonYoklama = System.currentTimeMillis()
                        if (c.surum.isNotBlank()) bilgisayarSurumu = c.surum
                        bilgisayarDurumu = BilgisayarDurumu.Hazir(c.bilgisayar, c.yazici, c.yaziciVar)
                        YazdirmaDurumu.Basarili(
                            secili.size * adet,
                            c.bilgisayar.ifBlank { "bilgisayar" },
                            sorun = if (c.sorunVardi) c.sorun.ifBlank { "hata" } else "",
                        )
                    }
                    sonuc.bilinmiyor -> YazdirmaDurumu.Basarili(
                        secili.size * adet, ayarlar.bilgisayarAdi?.ifBlank { null } ?: "bilgisayar",
                        sorun = sonuc.sorun, bilinmiyor = true,
                    )
                    else -> {
                        yaziciDurumu = YaziciDurumu.Hazir(null)
                        YazdirmaDurumu.Basarili(secili.size * adet)
                    }
                }
            }
            is Yazdirici.Sonuc.Yarim -> {
                val c = sonuc.cevap
                sonYoklama = System.currentTimeMillis()
                if (c.surum.isNotBlank()) bilgisayarSurumu = c.surum
                bilgisayarDurumu = BilgisayarDurumu.Hazir(c.bilgisayar, c.yazici, c.yaziciVar)
                YazdirmaDurumu.Yarim(
                    c.basilan,
                    if (c.toplam > 0) c.toplam else secili.size * adet,
                    c.bilgisayar.ifBlank { "bilgisayar" },
                    c.sorun,
                )
            }
            is Yazdirici.Sonuc.Hata -> YazdirmaDurumu.Hata(sonuc.mesaj, sonuc.yedekOner)
        }
    }

    // ---------------- Tara ve yazdır ----------------

    /** Ana ekrandaki tarayıcı kapandı: sayfa varsa "Tara ve yazdır" ekranı açılır. */
    fun taraYazdirBasla(sonuc: GmsDocumentScanningResult?) {
        if (taraYazdir.al(sonuc, ayarlar.renkli)) git(Ekran.TaraYazdir)
    }

    /** Taranan sayfaları (döndürülmüş halleriyle) hiçbir yere kaydetmeden yazdırır. */
    fun taramayiYazdir() {
        val t = taraYazdir
        val n = t.sayfalar.sayfaSayisi
        if (n == 0 || yazdirmaIsi?.isActive == true) return
        if (ayarlar.yazici == null && ayarlar.bilgisayar == null) {
            git(Ekran.Yazici)
            return
        }
        ayarlar.renkli = t.renkli
        val adet = t.kopya
        val renk = t.renkli
        yazdirmaIsi = viewModelScope.launch {
            yazdirma = YazdirmaDurumu.Hazirlaniyor(0, n)
            val yeni = try {
                val dosyalar = t.dosyalar()
                withContext(Cizim.dispatcher) {
                    Cizim.kilit.withLock {
                        belge?.kapat()
                        belge = null
                        BelgeYukleyici.resimlerden("Tarama", dosyalar)
                    }
                }
            } catch (e: Throwable) {
                if (e is CancellationException && !isActive) throw e
                yazdirma = YazdirmaDurumu.Hata("Sayfalar hazırlanamadı.", false)
                return@launch
            }
            belge = yeni
            belgeAdi = yeni.ad
            sayfalar.clear()
            sayfalar.addAll(yeni.sayfalar.map { SayfaDurumu(it) })
            kopya = adet
            renkli = renk
            sonIs = SonIs(yeni.sayfalar.indices.toList(), adet)
            yazdirIc(yeni.sayfalar, adet)
            if (yazdirma is YazdirmaDurumu.Basarili) t.yazdirildi = true
        }
    }

    /** Tara ve yazdır bitti ya da vazgeçildi: sayfalar silinir, ana ekrana dönülür. */
    fun taraYazdirKapat() {
        belgeyiKapat()
        taraYazdir.sayfalar.temizle()
        viewModelScope.launch(Cizim.dispatcher) { Cizim.kilit.withLock { taraYazdir.dosyalariSil() } }
    }

    /** Telefonun kendi yazdırma ekranıyla (yedek yol). */
    fun sistemleYazdir(activity: Activity) {
        val secili = sayfalar.filter { it.secili }.map { it.sayfa }
        if (secili.isEmpty()) return
        yazdirmaIsi = viewModelScope.launch {
            yazdirma = YazdirmaDurumu.Hazirlaniyor(0, secili.size)
            val dosya = runCatching {
                withContext(Cizim.dispatcher) {
                    Cizim.kilit.withLock {
                        SistemYazdirma.pdfHazirla(app, secili, ayarlar) { s, t ->
                            ana.post { yazdirma = YazdirmaDurumu.Hazirlaniyor(s, t) }
                        }
                    }
                }
            }
            yazdirma = YazdirmaDurumu.Bos
            dosya.onSuccess { SistemYazdirma.baslat(activity, it, belgeAdi.ifBlank { "Çıktı" }, renkli) }
                .onFailure { yazdirma = YazdirmaDurumu.Hata("Sayfalar hazırlanamadı.", false) }
        }
    }

    fun yazdirmaDurumunuKapat() {
        if (yazdirmaIsi?.isActive == true) {
            // Kâğıda çıkması beklenirken pencere kapatılabilir: iş bilgisayarda sürer, telefon beklemeyi bırakır.
            val d = yazdirma
            if (d !is YazdirmaDurumu.Basiliyor && d !is YazdirmaDurumu.Sorun) return
            yazdirmaIsi?.cancel()
        }
        yazdirma = YazdirmaDurumu.Bos
    }

    // ---------------- İş bilgisayarı ----------------

    /**
     * Ana ekranda ya da belge açılınca: eşleşmiş bilgisayara, yoksa yazıcıya bakar.
     * Bilgisayara her yoklama ntfy'de iki mesaj harcar; hazırsa 5 dakikada bir sorulur.
     */
    fun durumlariKontrolEt() {
        if (ayarlar.bilgisayar != null) {
            val bayat = System.currentTimeMillis() - sonYoklama > 5 * 60_000
            if (bilgisayarDurumu !is BilgisayarDurumu.Hazir || bayat) bilgisayarYokla(arkaPlan = true)
        } else if (yazici != null && yaziciDurumu !is YaziciDurumu.Hazir) {
            yaziciyiKontrolEt()
        }
    }

    /** [arkaPlan]: durum zaten "hazır"sa denetim sırasında "Bakılıyor…" gösterilmez. */
    fun bilgisayarYokla(arkaPlan: Boolean = false) {
        val a = ayarlar.bilgisayar ?: run {
            bilgisayarDurumu = BilgisayarDurumu.Eslesmedi
            return
        }
        if (yoklamaIsi?.isActive == true) return
        yoklamaIsi = viewModelScope.launch {
            if (!arkaPlan || bilgisayarDurumu !is BilgisayarDurumu.Hazir) bilgisayarDurumu = BilgisayarDurumu.Kontrol
            val c = withContext(Dispatchers.IO) { runCatching { BilgisayarKanali(a).yokla() }.getOrNull() }
            if (ayarlar.bilgisayar == null) return@launch
            bilgisayarDurumu = if (c == null) {
                BilgisayarDurumu.CevapYok
            } else {
                sonYoklama = System.currentTimeMillis()
                if (c.surum.isNotBlank()) bilgisayarSurumu = c.surum
                if (c.bilgisayar.isNotBlank()) ayarlar.bilgisayarAdi = c.bilgisayar
                BilgisayarDurumu.Hazir(c.bilgisayar, c.yazici, c.yaziciVar)
            }
        }
    }

    /** Bilgisayardaki Çıktı penceresindeki QR kodu Google'ın kod okuyucusuyla okutur. */
    fun bilgisayarEslestir(activity: Activity) {
        val secenek = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).build()
        val tarayici = GmsBarcodeScanning.getClient(activity, secenek)
        val moduller = ModuleInstall.getClient(activity)
        moduller.areModulesAvailable(tarayici)
            .addOnSuccessListener { d ->
                if (d.areModulesAvailable()) {
                    qrOku(tarayici)
                } else {
                    // Okuyucu, Google Play hizmetleri tarafından ilk kullanımda indirilir.
                    Toast.makeText(app, "QR okuyucu hazırlanıyor, birkaç saniye sonra tekrar dene", Toast.LENGTH_LONG).show()
                    moduller.installModules(ModuleInstallRequest.newBuilder().addApi(tarayici).build())
                }
            }
            .addOnFailureListener { qrOku(tarayici) }
    }

    private fun qrOku(tarayici: GmsBarcodeScanner) {
        tarayici.startScan()
            .addOnSuccessListener { kod ->
                val a = Anahtarlar.qrdanOku(kod.rawValue)
                if (a == null) {
                    Toast.makeText(app, "Bu, bilgisayardaki Çıktı'nın kodu değil", Toast.LENGTH_LONG).show()
                    return@addOnSuccessListener
                }
                ayarlar.bilgisayar = a
                ayarlar.bilgisayarAdi = null
                yoklamaIsi?.cancel()
                sonYoklama = 0L
                bilgisayarDurumu = BilgisayarDurumu.Bilinmiyor
                bilgisayarYokla()
                if (ekran == Ekran.Yazici && gecmis.lastOrNull().yazdirmaEkrani()) geri()
            }
            .addOnFailureListener { e ->
                Toast.makeText(app, "QR kodu okunamadı: ${e.message}", Toast.LENGTH_LONG).show()
            }
    }

    fun bilgisayarEslesmesiniKaldir() {
        yoklamaIsi?.cancel()
        ayarlar.bilgisayar = null
        bilgisayarDurumu = BilgisayarDurumu.Eslesmedi
    }

    // ---------------- Yazıcı ----------------

    fun yaziciyiKontrolEt() {
        val k = ayarlar.yazici ?: run {
            yaziciDurumu = YaziciDurumu.Bilinmiyor
            return
        }
        if (kontrolIsi?.isActive == true) return
        kontrolIsi = viewModelScope.launch {
            yaziciDurumu = YaziciDurumu.Kontrol
            val baglanti = Yazdirici(app, ayarlar).yaziciyaBaglan()
            yazici = ayarlar.yazici ?: k
            yaziciDurumu = when (baglanti) {
                is Yazdirici.Baglanti.Tamam -> YaziciDurumu.Hazir(baglanti.oz.sorun())
                is Yazdirici.Baglanti.Hata -> YaziciDurumu.Ulasilamadi(baglanti.neden, baglanti.wifiYok)
            }
        }
    }

    fun yaziciAra() {
        if (araniyor) return
        araniyor = true
        bulunanlar.clear()
        viewModelScope.launch {
            runCatching {
                YaziciBulucu(app).ara(7_000L) { b -> if (bulunanlar.none { it.anahtar == b.anahtar }) bulunanlar.add(b) }
            }
            araniyor = false
        }
    }

    fun yaziciSec(b: BulunanYazici) = yaziciKaydet(b.kayit())

    fun yaziciElleEkle(adres: String) {
        val temiz = adres.trim().removePrefix("http://").removePrefix("ipp://").substringBefore('/')
        if (temiz.isEmpty()) return
        val host = temiz.substringBefore(':')
        val port = temiz.substringAfter(':', "631").toIntOrNull() ?: 631
        viewModelScope.launch {
            yaziciDurumu = YaziciDurumu.Kontrol
            val sonuc = withContext(Dispatchers.IO) {
                runCatching {
                    val ag = YaziciAgi.bul(app, host)
                    YaziciOzellikleri.coz(IppIstemci(host, port, "ipp/print", YaziciAgi.acici(ag)).ozellikleriAl())
                }
            }
            val oz = sonuc.getOrNull()
            if (oz == null) {
                val neden = sonuc.exceptionOrNull()?.let { IppIstemci.hataAciklamasi(it) } ?: "bilinmiyor"
                yaziciDurumu = YaziciDurumu.Ulasilamadi(neden, wifiYok = false)
                Toast.makeText(app, "$host adresinde yazıcıya ulaşılamadı ($neden)", Toast.LENGTH_LONG).show()
            } else {
                yaziciKaydet(KayitliYazici(oz.model ?: host, host, port, "ipp/print", oz.model, oz.uuid))
            }
        }
    }

    private fun yaziciKaydet(k: KayitliYazici) {
        ayarlar.yazici = k
        yazici = k
        kontrolIsi?.cancel()
        yaziciyiKontrolEt()
        // Yazdırmaya çalışırken yazıcı seçmeye gelindiyse, seçince sayfalara dön.
        if (ekran == Ekran.Yazici && gecmis.lastOrNull().yazdirmaEkrani()) geri()
    }

    fun testSayfasi() {
        viewModelScope.launch {
            val f = withContext(Dispatchers.IO) { TestSayfasi.olustur(app) }
            belgeAc(listOf(Uri.fromFile(f)), paylasim = false)
        }
    }

    // ---------------- Ayarlar ----------------

    fun varsayilanRenk(r: Boolean) {
        ayarlar.renkli = r
        renkli = r
    }

    fun yatayYonDegistir(y: YatayYon) {
        if (y == yatayYon) return
        ayarlar.yatayYon = y
        yatayYon = y
        if (sayfalar.isNotEmpty()) onizlemeleriUret()
    }

    fun kenarDegistir(mm: Float) {
        if (mm == kenarMm) return
        ayarlar.kenarMm = mm
        kenarMm = mm
        if (sayfalar.isNotEmpty()) onizlemeleriUret()
    }

    // ---------------- Güncelleme ----------------

    fun guncellemeDenetle(sessiz: Boolean) {
        viewModelScope.launch {
            val sonuc = runCatching { Guncelleme.denetle() }
            guncelleme = sonuc.getOrNull()
            if (!sessiz) {
                val mesaj = when {
                    sonuc.isFailure -> "Güncellemeye bakılamadı (internet?)"
                    guncelleme == null -> "Uygulama güncel"
                    else -> null
                }
                mesaj?.let { Toast.makeText(app, it, Toast.LENGTH_SHORT).show() }
            }
        }
    }

    fun guncellemeyiKur(activity: Activity) {
        val b = guncelleme ?: return
        if (guncellemeIndiriliyor != null) return
        if (!activity.packageManager.canRequestPackageInstalls()) {
            Toast.makeText(activity, "Çıktı'ya \"Bilinmeyen uygulamaları yükle\" izni ver, sonra tekrar Güncelle'ye bas", Toast.LENGTH_LONG).show()
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")),
            )
            return
        }
        viewModelScope.launch {
            guncellemeIndiriliyor = 0
            try {
                val apk = Guncelleme.indir(app, b) { y -> ana.post { guncellemeIndiriliyor = y } }
                if (!Guncelleme.imzaUyumlu(app, apk)) {
                    Toast.makeText(app, "Bu sürüm farklı imzalı. Uygulamayı silip GitHub'dan yeniden kurman gerekiyor.", Toast.LENGTH_LONG).show()
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Guncelleme.SAYFA)))
                } else {
                    withContext(Dispatchers.IO) { Guncelleme.kur(app, apk) }
                }
            } catch (e: Exception) {
                Toast.makeText(app, "Güncelleme indirilemedi: ${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                guncellemeIndiriliyor = null
            }
        }
    }

    override fun onCleared() {
        val b = belge ?: return
        belge = null
        CoroutineScope(Cizim.dispatcher).launch { Cizim.kilit.withLock { b.kapat() } }
    }
}

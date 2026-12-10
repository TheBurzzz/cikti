package com.cikti.app.tarama

import android.app.Activity
import android.app.Application
import android.net.Uri
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.google.android.gms.common.moduleinstall.ModuleInstall
import com.google.android.gms.common.moduleinstall.ModuleInstallRequest
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Google'ın belge tarayıcı ekranı: kenar bulma, kırpma. Galeriye kaydetmez, kamera izni gerekmez. */
object Tarayici {
    fun ac(activity: Activity, baslat: (IntentSenderRequest) -> Unit) {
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
                Toast.makeText(activity.applicationContext, "Tarayıcı hazırlanıyor, birkaç saniye sonra tekrar dene", Toast.LENGTH_LONG).show()
            }
    }
}

/**
 * Son taramanın sayfaları: küçük resimler, tek dokunuşla döndürme ve arka planda hazırlanan JPEG'ler.
 * "Tara" (OneDrive'a kaydet) ile "Tara ve yazdır" ikisi de kullanır.
 */
class TaranmisSayfalar(private val app: Application, private val kapsam: CoroutineScope) {
    var sayfaSayisi by mutableIntStateOf(0)
        private set
    val kucukler = mutableStateListOf<ImageBitmap?>()

    /** Her sayfanın saat yönünde dönüşü (0, 90, 180, 270). */
    val donusler = mutableStateListOf<Int>()

    val bos: Boolean get() = sayfaSayisi == 0

    private var uriler: List<Uri> = emptyList()
    private var hazirlik: Deferred<List<ByteArray>>? = null
    private var kalite = 75

    /** Tarayıcı kapandı. Sayfa yoksa (vazgeçildiyse) false. */
    fun al(sonuc: GmsDocumentScanningResult?, dpi: Int, kalite: Int): Boolean =
        al(sonuc?.pages?.mapNotNull { it.imageUri }.orEmpty(), dpi, kalite)

    /** Sayfalar [dpi] ve [kalite] ile arka planda hazırlanmaya başlar; bu sırada küçük resimler gösterilir. */
    fun al(gelen: List<Uri>, dpi: Int, kalite: Int): Boolean {
        if (gelen.isEmpty()) return false
        birak(haric = gelen.toSet())
        uriler = gelen
        this.kalite = kalite
        sayfaSayisi = gelen.size
        donusler.addAll(List(gelen.size) { 0 })
        kucukler.addAll(List(gelen.size) { null })
        hazirlik = hazirla(dpi, kalite)
        kapsam.launch {
            gelen.forEachIndexed { i, u ->
                val b = withContext(Dispatchers.IO) { TaramaSayfasi.kucukResim(app, u) }
                if (uriler === gelen && i < kucukler.size) kucukler[i] = b?.asImageBitmap()
            }
        }
        return true
    }

    private fun hazirla(dpi: Int, kalite: Int): Deferred<List<ByteArray>> {
        val u = uriler
        return kapsam.async(Dispatchers.Default) { u.map { TaramaSayfasi.hazirla(app, it, dpi, kalite) } }
    }

    /** Sayfayı saat yönünde 90° döndürür. */
    fun dondur(i: Int) {
        if (i in donusler.indices) donusler[i] = (donusler[i] + 90) % 360
    }

    /**
     * Döndürülmüş sayfalar (hazırlık bitene kadar bekler). Toplamı [sinir] baytı aşarsa bir kez
     * [kucukDpi] / [kucukKalite] ile yeniden hazırlanır.
     */
    suspend fun jpegler(sinir: Long = Long.MAX_VALUE, kucukDpi: Int = 150, kucukKalite: Int = 65): List<ByteArray> {
        val h = hazirlik ?: error("taranan sayfa yok")
        var sayfalar = h.await()
        if (sayfalar.sumOf { it.size.toLong() } > sinir) {
            sayfalar = runCatching { hazirla(kucukDpi, kucukKalite).await() }.getOrDefault(sayfalar)
        }
        val donus = donusler.toList()
        val k = kalite
        return withContext(Dispatchers.Default) {
            sayfalar.mapIndexed { i, s -> TaramaSayfasi.dondur(s, donus.getOrElse(i) { 0 }, k) }
        }
    }

    /** Sayfalar bırakılır; tarayıcının telefonda bıraktığı asıl resimler de silinir. */
    fun temizle() = birak(haric = emptySet())

    private fun birak(haric: Set<Uri>) {
        hazirlik?.cancel()
        hazirlik = null
        val eski = uriler.filter { it !in haric }
        uriler = emptyList()
        sayfaSayisi = 0
        kucukler.clear()
        donusler.clear()
        if (eski.isNotEmpty()) kapsam.launch(Dispatchers.IO) { asillariSil(eski) }
    }

    /** Tarayıcı resimleri uygulamanın önbelleğine koyar; yalnızca oradakiler silinir. */
    private fun asillariSil(liste: List<Uri>) {
        val onbellek = runCatching { app.cacheDir.canonicalPath + File.separator }.getOrNull() ?: return
        for (u in liste) {
            if (u.scheme != "file") continue
            val yol = u.path ?: continue
            runCatching {
                val f = File(yol)
                if (f.canonicalPath.startsWith(onbellek)) f.delete()
            }
        }
    }
}

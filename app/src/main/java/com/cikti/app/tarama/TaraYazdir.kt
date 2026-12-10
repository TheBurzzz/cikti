package com.cikti.app.tarama

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Tara ve yazdır: taranan sayfalar hiçbir yere kaydedilmeden yazdırılır (OneDrive'a gitmez).
 * Yazdırma, PDF yazdırmayla aynı yoldan gider: telefon yazıcının Wi-Fi'ındaysa doğrudan, değilse bilgisayar üzerinden.
 * Sayfalar yalnızca iş sürerken uygulamanın önbelleğinde durur, çıkınca silinir.
 */
class TaraYazdir(app: Application, kapsam: CoroutineScope) {
    val sayfalar = TaranmisSayfalar(app, kapsam)
    var kopya by mutableIntStateOf(1)
    var renkli by mutableStateOf(false)

    /** En az bir kez yazdırıldıysa çıkarken "silinsin mi?" diye sorulmaz. */
    var yazdirildi by mutableStateOf(false)

    private val klasor = File(app.cacheDir, "tara-yazdir")

    /** Tarayıcı kapandı. Sayfa yoksa (vazgeçildiyse) false. */
    fun al(sonuc: GmsDocumentScanningResult?, renkliVarsayilan: Boolean): Boolean {
        if (!sayfalar.al(sonuc, DPI, KALITE)) return false
        kopya = 1
        renkli = renkliVarsayilan
        yazdirildi = false
        return true
    }

    /** Döndürülmüş sayfaları yazdırmak için önbellekte JPEG dosyası yapar (1.jpg, 2.jpg…). */
    suspend fun dosyalar(): List<File> {
        val jpegler = sayfalar.jpegler()
        return withContext(Dispatchers.IO) {
            klasor.deleteRecursively()
            klasor.mkdirs()
            jpegler.mapIndexed { i, b -> File(klasor, "${i + 1}.jpg").apply { writeBytes(b) } }
        }
    }

    /** Önbellekteki sayfa dosyalarını siler (yazdırma bitip belge kapandıktan sonra çağrılmalı). */
    fun dosyalariSil() {
        klasor.deleteRecursively()
    }

    companion object {
        /** Yazdırmaya yetecek çözünürlük: A4'ü 300 dpi ile dolduracak kadar (büyütmez). */
        const val DPI = 300
        const val KALITE = 85
    }
}

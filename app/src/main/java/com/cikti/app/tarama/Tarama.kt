package com.cikti.app.tarama

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.roundToInt

/**
 * Taranmış, OneDrive'a yüklenmeyi bekleyen model (bir PDF). Sayfalar uygulamanın kendi klasöründe JPEG olarak
 * durur (galeriye gitmez); bilgisayar kaydedip cevap verince silinir.
 */
data class TaramaIsi(
    val no: String,
    val musteri: String,
    val grup: String,
    val ad: String,
    val kopya: Int,
    val yazdir: Boolean,
    val zaman: Long,
    val sayfaSayisi: Int,
) {
    val yol: String get() = "$musteri › $grup › $ad.pdf"
}

/** Yüklenmeyi bekleyen taramalar: files/taramalar/<no>/ (bilgi.json + 1.jpg, 2.jpg…). */
object TaramaDeposu {
    private fun kok(c: Context) = File(c.filesDir, "taramalar")
    private fun klasor(c: Context, no: String) = File(kok(c), no)

    fun kaydet(c: Context, t: TaramaIsi, sayfalar: List<ByteArray>) {
        val k = klasor(c, t.no)
        k.mkdirs()
        sayfalar.forEachIndexed { i, b -> File(k, "${i + 1}.jpg").writeBytes(b) }
        bilgiYaz(k, t, sayfalar.size)
    }

    /** Adı (ya da başka bilgisi) değişen taramayı yeniden yazar; sayfalar aynı kalır. */
    fun guncelle(c: Context, t: TaramaIsi) {
        val k = klasor(c, t.no)
        if (k.isDirectory) bilgiYaz(k, t, t.sayfaSayisi)
    }

    private fun bilgiYaz(k: File, t: TaramaIsi, sayfa: Int) {
        val j = JSONObject()
            .put("no", t.no)
            .put("musteri", t.musteri)
            .put("grup", t.grup)
            .put("ad", t.ad)
            .put("kopya", t.kopya)
            .put("yazdir", t.yazdir)
            .put("zaman", t.zaman)
            .put("sayfa", sayfa)
        // En son yazılır: bilgi.json varsa sayfalar tamdır.
        File(k, "bilgi.json.yeni").apply { writeText(j.toString()) }.renameTo(File(k, "bilgi.json"))
    }

    fun liste(c: Context): List<TaramaIsi> =
        kok(c).listFiles()?.mapNotNull { oku(it) }?.sortedBy { it.zaman } ?: emptyList()

    fun sayfalar(c: Context, t: TaramaIsi): List<ByteArray> {
        val k = klasor(c, t.no)
        return (1..t.sayfaSayisi).map { File(k, "$it.jpg").readBytes() }
    }

    fun sil(c: Context, no: String) {
        klasor(c, no).deleteRecursively()
    }

    private fun oku(k: File): TaramaIsi? = runCatching {
        val j = JSONObject(File(k, "bilgi.json").readText())
        TaramaIsi(
            no = j.getString("no"),
            musteri = j.getString("musteri"),
            grup = j.getString("grup"),
            ad = j.getString("ad"),
            kopya = j.optInt("kopya", 1),
            yazdir = j.optBoolean("yazdir", true),
            zaman = j.optLong("zaman"),
            sayfaSayisi = j.getInt("sayfa"),
        )
    }.getOrNull()
}

object TaramaSayfasi {
    /**
     * Tarayıcının verdiği sayfa resmini A4'ü [dpi] ile dolduracak boyuta kadar küçültüp (büyütmez) JPEG yapar.
     * Bilgisayar bunlardan A4 sayfalı PDF yapar ve aynı resimleri yazdırır.
     */
    fun hazirla(c: Context, uri: Uri, dpi: Int = 200, kalite: Int = 75): ByteArray {
        val uzun = (11.69 * dpi).roundToInt()
        val kisa = (8.27 * dpi).roundToInt()
        val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, sinir) }
        val w = sinir.outWidth
        val h = sinir.outHeight
        require(w > 0 && h > 0) { "sayfa okunamadı" }
        val donus = runCatching {
            c.contentResolver.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees }
        }.getOrDefault(0)
        // Döndürülünce yatay/dikey değişiyorsa hedef boyut ona göre.
        val (dg, dy) = if (donus % 180 == 0) w to h else h to w
        val (hg, hy) = if (dg > dy) uzun to kisa else kisa to uzun
        val olcek = minOf(1.0, hg.toDouble() / dg, hy.toDouble() / dy)
        var ornek = 1
        while (w / (ornek * 2) >= w * olcek && h / (ornek * 2) >= h * olcek) ornek *= 2
        val secenek = BitmapFactory.Options().apply {
            inSampleSize = ornek
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val ham = c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, secenek) }
            ?: error("sayfa okunamadı")
        val hedefG = (w * olcek).roundToInt().coerceAtLeast(1)
        val hedefY = (h * olcek).roundToInt().coerceAtLeast(1)
        val m = Matrix().apply {
            postScale(hedefG.toFloat() / ham.width, hedefY.toFloat() / ham.height)
            if (donus != 0) postRotate(donus.toFloat())
        }
        val son = if (donus == 0 && ham.width == hedefG && ham.height == hedefY) ham
        else Bitmap.createBitmap(ham, 0, 0, ham.width, ham.height, m, true).also { if (it !== ham) ham.recycle() }
        return ByteArrayOutputStream().use { o ->
            son.compress(Bitmap.CompressFormat.JPEG, kalite, o)
            son.recycle()
            o.toByteArray()
        }
    }

    /** Sayfa listesinde gösterilecek küçük resim (EXIF yönüne göre düzeltilmiş). */
    fun kucukResim(c: Context, uri: Uri, enUzun: Int = 480): Bitmap? = runCatching {
        val sinir = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, sinir) }
        var ornek = 1
        while (maxOf(sinir.outWidth, sinir.outHeight) / (ornek * 2) >= enUzun) ornek *= 2
        val bmp = c.contentResolver.openInputStream(uri)!!.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = ornek })
        } ?: return@runCatching null
        val donus = runCatching {
            c.contentResolver.openInputStream(uri)!!.use { ExifInterface(it).rotationDegrees }
        }.getOrDefault(0)
        if (donus == 0) bmp
        else Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(donus.toFloat()) }, true)
    }.getOrNull()

    /** Hazırlanmış sayfayı saat yönünde [derece] (90'ın katı) döndürür. */
    fun dondur(jpeg: ByteArray, derece: Int, kalite: Int = 75): ByteArray {
        val d = ((derece % 360) + 360) % 360
        if (d == 0) return jpeg
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: error("sayfa okunamadı")
        val don = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(d.toFloat()) }, true)
        if (don !== bmp) bmp.recycle()
        return ByteArrayOutputStream().use { o ->
            don.compress(Bitmap.CompressFormat.JPEG, kalite, o)
            don.recycle()
            o.toByteArray()
        }
    }

    /** Dosya ve klasör adlarında olamayacak karakterleri atar (bilgisayar da ayrıca temizler). */
    fun adTemizle(ad: String): String {
        val gecersiz = "\\/:*?\"<>|"
        val s = ad.map { if (it in gecersiz || it.isISOControl()) ' ' else it }.joinToString("")
            .split(' ').filter { it.isNotEmpty() }.joinToString(" ")
            .trimEnd('.', ' ')
        return if (s.endsWith(".pdf", ignoreCase = true)) s.dropLast(4).trimEnd() else s
    }

    /** Öneri süzmek için: küçük harf, Türkçe harfler sadeleşir (bilgisayardaki eşleştirmeyle aynı). */
    fun katla(s: String): String {
        val sb = StringBuilder()
        for (c0 in java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)) {
            if (Character.getType(c0) == Character.NON_SPACING_MARK.toInt()) continue
            val c = when (val k = c0.lowercaseChar()) {
                'ı' -> 'i'
                'ş' -> 's'
                'ğ' -> 'g'
                'ü' -> 'u'
                'ö' -> 'o'
                'ç' -> 'c'
                else -> k
            }
            sb.append(c)
        }
        return sb.toString().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
    }
}

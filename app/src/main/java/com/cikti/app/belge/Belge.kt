package com.cikti.app.belge

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** PdfRenderer aynı anda tek sayfa açabildiği için bütün çizimler tek iş parçacığında ve bu kilitle yapılır. */
object Cizim {
    val dispatcher = Executors.newSingleThreadExecutor { r -> Thread(r, "cikti-cizim") }.asCoroutineDispatcher()
    val kilit = Mutex()
}

sealed class Kaynak(val ad: String) {
    class Pdf(ad: String, val dosya: File, val pfd: ParcelFileDescriptor, val renderer: PdfRenderer) : Kaynak(ad)
    class Resim(ad: String, val dosya: File) : Kaynak(ad)
}

/** [genislik] × [yukseklik]: sayfanın göründüğü haliyle boyutu (PDF'te punto, resimde piksel). */
class Sayfa(val kaynak: Kaynak, val index: Int, val genislik: Float, val yukseklik: Float) {
    val yatay: Boolean get() = genislik > yukseklik
}

class BelgeHatasi(mesaj: String) : Exception(mesaj)

class YuklenenBelge(val ad: String, val kaynaklar: List<Kaynak>, val sayfalar: List<Sayfa>) {
    fun kapat() = BelgeYukleyici.kapat(kaynaklar)
}

object BelgeYukleyici {
    private enum class Tur { PDF, RESIM, DIGER }

    fun yukle(context: Context, uriler: List<Uri>): YuklenenBelge {
        val klasor = File(context.cacheDir, "girdi").apply { mkdirs() }
        klasor.listFiles()?.forEach { it.delete() }
        val kaynaklar = mutableListOf<Kaynak>()
        val sayfalar = mutableListOf<Sayfa>()
        val adlar = mutableListOf<String>()
        try {
            uriler.forEachIndexed { i, uri ->
                val ad = adBul(context, uri) ?: "Belge ${i + 1}"
                val dosya = File(klasor, "g$i")
                val giris = try {
                    context.contentResolver.openInputStream(uri)
                } catch (e: Exception) {
                    null
                } ?: throw BelgeHatasi("$ad okunamadı")
                giris.use { g -> dosya.outputStream().use { g.copyTo(it) } }
                when (turBul(dosya)) {
                    Tur.PDF -> {
                        val pfd = ParcelFileDescriptor.open(dosya, ParcelFileDescriptor.MODE_READ_ONLY)
                        val renderer = try {
                            PdfRenderer(pfd)
                        } catch (e: SecurityException) {
                            pfd.close(); throw BelgeHatasi("$ad şifreli, açılamadı")
                        } catch (e: IOException) {
                            pfd.close(); throw BelgeHatasi("$ad açılamadı, dosya bozuk olabilir")
                        }
                        val k = Kaynak.Pdf(ad, dosya, pfd, renderer)
                        kaynaklar += k
                        for (p in 0 until renderer.pageCount) {
                            renderer.openPage(p).use { s -> sayfalar += Sayfa(k, p, s.width.toFloat(), s.height.toFloat()) }
                        }
                    }
                    Tur.RESIM -> {
                        val (g, y) = resimBoyutu(dosya) ?: throw BelgeHatasi("$ad açılamadı")
                        val k = Kaynak.Resim(ad, dosya)
                        kaynaklar += k
                        sayfalar += Sayfa(k, 0, g.toFloat(), y.toFloat())
                    }
                    Tur.DIGER -> throw BelgeHatasi("$ad yazdırılabilecek bir dosya değil (PDF ya da resim olmalı)")
                }
                adlar += ad
            }
        } catch (e: Exception) {
            kapat(kaynaklar)
            throw e
        }
        if (sayfalar.isEmpty()) {
            kapat(kaynaklar)
            throw BelgeHatasi("Belgede sayfa yok")
        }
        val ad = if (adlar.size == 1) adlar[0] else "${adlar.size} dosya"
        return YuklenenBelge(ad, kaynaklar, sayfalar)
    }

    /** Telefonda hazırlanmış resim dosyalarından belge (dosyalar kopyalanmaz). Taranan sayfaları yazdırırken. */
    fun resimlerden(ad: String, dosyalar: List<File>): YuklenenBelge {
        val kaynaklar = mutableListOf<Kaynak>()
        val sayfalar = mutableListOf<Sayfa>()
        for (f in dosyalar) {
            val (g, y) = resimBoyutu(f) ?: throw BelgeHatasi("${f.name} açılamadı")
            val k = Kaynak.Resim(ad, f)
            kaynaklar += k
            sayfalar += Sayfa(k, 0, g.toFloat(), y.toFloat())
        }
        if (sayfalar.isEmpty()) throw BelgeHatasi("Belgede sayfa yok")
        return YuklenenBelge(ad, kaynaklar, sayfalar)
    }

    fun kapat(kaynaklar: List<Kaynak>) {
        kaynaklar.forEach {
            if (it is Kaynak.Pdf) {
                runCatching { it.renderer.close() }
                runCatching { it.pfd.close() }
            }
        }
    }

    private fun adBul(context: Context, uri: Uri): String? {
        if (uri.scheme == "file") return uri.lastPathSegment
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    private fun turBul(dosya: File): Tur {
        val bas = ByteArray(1024)
        val n = dosya.inputStream().use { it.read(bas) }
        if (n <= 0) return Tur.DIGER
        val metin = String(bas, 0, n, Charsets.ISO_8859_1)
        if (metin.contains("%PDF")) return Tur.PDF
        fun b(i: Int) = bas[i].toInt() and 0xFF
        if (n >= 3 && b(0) == 0xFF && b(1) == 0xD8 && b(2) == 0xFF) return Tur.RESIM
        if (n >= 8 && b(0) == 0x89 && metin.startsWith("PNG", 1)) return Tur.RESIM
        if (n >= 12 && metin.startsWith("RIFF") && metin.startsWith("WEBP", 8)) return Tur.RESIM
        if (n >= 12 && metin.startsWith("ftyp", 4) && listOf("heic", "heix", "mif1", "msf1", "avif").any { metin.startsWith(it, 8) }) return Tur.RESIM
        return Tur.DIGER
    }

    /** EXIF yönü uygulanmış (görünen) boyut. */
    private fun resimBoyutu(dosya: File): Pair<Int, Int>? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(dosya.path, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        val yon = runCatching { ExifInterface(dosya.path).rotationDegrees }.getOrDefault(0)
        return if (yon == 90 || yon == 270) Pair(o.outHeight, o.outWidth) else Pair(o.outWidth, o.outHeight)
    }
}

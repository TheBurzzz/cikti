package com.cikti.app.belge

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import java.io.Closeable

/**
 * Bir sayfayı [kagitGenislik] × [kagitYukseklik] piksellik dikey kâğıda yerleştirip çizer.
 * Büyük çözünürlükte belleği korumak için kâğıt yatay şeritler halinde çizilebilir.
 * Cizim.dispatcher üzerinde ve Cizim.kilit tutulurken kullanılmalı.
 */
class SayfaCizimi(
    sayfa: Sayfa,
    kagitGenislik: Int,
    kagitYukseklik: Int,
    kenar: Float,
    yon: YatayYon,
) : Closeable {
    private var pdfSayfa: PdfRenderer.Page? = null
    private var resim: Bitmap? = null
    private val boya = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
    val yerlesim: Yerlesim

    init {
        val kg = kagitGenislik.toFloat()
        val ky = kagitYukseklik.toFloat()
        yerlesim = when (val k = sayfa.kaynak) {
            is Kaynak.Pdf -> {
                val p = k.renderer.openPage(sayfa.index)
                pdfSayfa = p
                Yerlestirici.hesapla(p.width.toFloat(), p.height.toFloat(), kg, ky, kenar, yon)
            }
            is Kaynak.Resim -> {
                val ilk = Yerlestirici.hesapla(sayfa.genislik, sayfa.yukseklik, kg, ky, kenar, yon)
                var ornek = 1
                while (ornek * 2 * ilk.olcek <= 1f) ornek *= 2
                val bmp = ImageDecoder.decodeBitmap(ImageDecoder.createSource(k.dosya)) { d, _, _ ->
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    d.setTargetSampleSize(ornek)
                }
                resim = bmp
                Yerlestirici.hesapla(bmp.width.toFloat(), bmp.height.toFloat(), kg, ky, kenar, yon)
            }
        }
    }

    /** Kâğıdın [ustSatir]'dan başlayan şeridini [hedef]'e çizer (hedefin yüksekliği kadar satır). */
    fun bantCiz(hedef: Bitmap, ustSatir: Int) {
        hedef.eraseColor(Color.WHITE)
        val m = matris(yerlesim.donusum.kaydir(0f, -ustSatir.toFloat()))
        pdfSayfa?.render(hedef, null, m, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        resim?.let { Canvas(hedef).drawBitmap(it, m, boya) }
    }

    override fun close() {
        pdfSayfa?.close()
        pdfSayfa = null
        resim?.recycle()
        resim = null
    }

    companion object {
        fun matris(d: Donusum): Matrix = Matrix().apply {
            setValues(floatArrayOf(d.a, d.c, d.e, d.b, d.d, d.f, 0f, 0f, 1f))
        }
    }
}

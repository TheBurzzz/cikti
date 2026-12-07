package com.cikti.app.yazici

import java.io.OutputStream
import java.nio.ByteBuffer

/**
 * PWG Raster (PWG 5102.4) sayfa başlığı. Tüm sayılar büyük-sonlu (big-endian) yazılır.
 * Renkli ise 24 bit sRGB, değilse 8 bit sGray.
 */
data class PwgBaslik(
    val dpi: Int,
    val genislikPx: Int,
    val yukseklikPx: Int,
    val renkli: Boolean,
    val toplamSayfa: Int,
    val kagitAdi: String = "iso_a4_210x297mm",
    val kagitGenislikPt: Int = 595,
    val kagitYukseklikPt: Int = 842,
    val kalite: Int = 4,
) {
    val baytPiksel: Int get() = if (renkli) 3 else 1
    val satirBayt: Int get() = genislikPx * baytPiksel

    fun bayt(): ByteArray {
        val b = ByteBuffer.allocate(BOYUT)
        metin(b, 0, "PwgRaster")          // MediaClass
        metin(b, 128, "stationery")       // MediaType
        b.putInt(276, dpi)                // HWResolution
        b.putInt(280, dpi)
        b.putInt(340, 1)                  // NumCopies
        b.putInt(352, kagitGenislikPt)    // PageSize (pt)
        b.putInt(356, kagitYukseklikPt)
        b.putInt(372, genislikPx)         // Width
        b.putInt(376, yukseklikPx)        // Height
        b.putInt(384, 8)                  // BitsPerColor
        b.putInt(388, 8 * baytPiksel)     // BitsPerPixel
        b.putInt(392, satirBayt)          // BytesPerLine
        b.putInt(396, 0)                  // ColorOrder: chunky
        b.putInt(400, if (renkli) RENK_SRGB else RENK_SGRAY)
        b.putInt(420, baytPiksel)         // NumColors
        b.putInt(452, toplamSayfa)        // TotalPageCount
        b.putInt(456, 1)                  // CrossFeedTransform
        b.putInt(460, 1)                  // FeedTransform
        b.putInt(480, 0xFFFFFF)           // AlternatePrimary
        b.putInt(484, kalite)             // PrintQuality
        metin(b, 1732, kagitAdi)          // PageSizeName
        return b.array()
    }

    companion object {
        const val BOYUT = 1796
        const val RENK_SGRAY = 18
        const val RENK_SRGB = 19
        val SENKRON: ByteArray = "RaS2".toByteArray(Charsets.US_ASCII)

        private fun metin(b: ByteBuffer, konum: Int, s: String) {
            val d = s.toByteArray(Charsets.US_ASCII)
            for (i in 0 until minOf(d.size, 63)) b.put(konum + i, d[i])
        }

        /** A4 kâğıdın verilen çözünürlükteki piksel boyutu (CUPS ile aynı yuvarlama). */
        fun a4Piksel(dpi: Int): Pair<Int, Int> =
            Pair((21000L * dpi / 2540L).toInt(), (29700L * dpi / 2540L).toInt())
    }
}

/**
 * Bir sayfanın satırlarını PWG Raster sıkıştırmasıyla yazar:
 * her satır grubu için "satır tekrar sayısı − 1", ardından piksel koşuları
 * (0–127: sonraki piksel n+1 kez; 129–255: 257−n tane düz piksel).
 */
class PwgSatirKodlayici(
    private val cikis: OutputStream,
    private val genislikPx: Int,
    private val baytPiksel: Int,
) {
    private val satirBayt = genislikPx * baytPiksel
    private val onceki = ByteArray(satirBayt)
    private var bekleyen = 0
    private val tampon = ByteArray(genislikPx * (baytPiksel + 1) + 2)

    fun satir(veri: ByteArray) {
        require(veri.size >= satirBayt)
        if (bekleyen in 1..255 && ayniMi(veri)) {
            bekleyen++
            return
        }
        if (bekleyen > 0) bosalt()
        System.arraycopy(veri, 0, onceki, 0, satirBayt)
        bekleyen = 1
    }

    fun bitir() {
        if (bekleyen > 0) bosalt()
        bekleyen = 0
    }

    private fun ayniMi(veri: ByteArray): Boolean {
        for (i in 0 until satirBayt) if (veri[i] != onceki[i]) return false
        return true
    }

    private fun bosalt() {
        cikis.write(bekleyen - 1)
        cikis.write(tampon, 0, kodla(onceki, tampon))
    }

    private fun kodla(s: ByteArray, h: ByteArray): Int {
        val bp = baytPiksel
        val n = genislikPx
        var i = 0
        var o = 0
        while (i < n) {
            var tekrar = 1
            while (i + tekrar < n && tekrar < 128 && pikselEsit(s, i, i + tekrar)) tekrar++
            if (tekrar > 1) {
                h[o++] = (tekrar - 1).toByte()
                System.arraycopy(s, i * bp, h, o, bp)
                o += bp
                i += tekrar
            } else {
                var say = 1
                while (i + say < n && say < 128) {
                    if (i + say + 1 < n && pikselEsit(s, i + say, i + say + 1)) break
                    say++
                }
                h[o++] = if (say == 1) 0 else (257 - say).toByte()
                System.arraycopy(s, i * bp, h, o, say * bp)
                o += say * bp
                i += say
            }
        }
        return o
    }

    private fun pikselEsit(s: ByteArray, a: Int, b: Int): Boolean {
        val x = a * baytPiksel
        val y = b * baytPiksel
        for (k in 0 until baytPiksel) if (s[x + k] != s[y + k]) return false
        return true
    }
}

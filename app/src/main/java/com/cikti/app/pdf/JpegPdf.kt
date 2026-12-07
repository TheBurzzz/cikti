package com.cikti.app.pdf

import java.io.Closeable
import java.io.OutputStream
import java.util.Locale

/**
 * Her sayfası tam sayfa bir JPEG olan en sade PDF'i akışa yazar.
 * Sayfa sayısı baştan bilinir; nesne numaraları: 1 katalog, 2 sayfalar, sonra her sayfa için 3 nesne.
 */
class JpegPdfYazici(
    cikis: OutputStream,
    private val sayfaSayisi: Int,
    private val genislikPt: Float = 595.28f,
    private val yukseklikPt: Float = 841.89f,
) : Closeable {
    private val c = SayacliCikis(cikis)
    private val konumlar = LongArray(3 + 3 * sayfaSayisi)
    private var yazilan = 0

    init {
        require(sayfaSayisi > 0)
        c.write("%PDF-1.4\n".toByteArray(Charsets.US_ASCII))
        c.write(byteArrayOf('%'.code.toByte(), 0xE2.toByte(), 0xE3.toByte(), 0xCF.toByte(), 0xD3.toByte(), '\n'.code.toByte()))
        nesne(1, "<< /Type /Catalog /Pages 2 0 R >>")
        val cocuklar = (0 until sayfaSayisi).joinToString(" ") { "${3 + 3 * it} 0 R" }
        nesne(2, "<< /Type /Pages /Kids [$cocuklar] /Count $sayfaSayisi >>")
    }

    fun sayfaEkle(jpeg: ByteArray, pikselGenislik: Int, pikselYukseklik: Int) {
        check(yazilan < sayfaSayisi) { "Fazla sayfa" }
        val sayfa = 3 + 3 * yazilan
        val icerik = sayfa + 1
        val resim = sayfa + 2
        yazilan++
        val g = s(genislikPt)
        val y = s(yukseklikPt)
        nesne(sayfa, "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $g $y] /Resources << /XObject << /Im0 $resim 0 R >> >> /Contents $icerik 0 R >>")
        akis(icerik, "", "q $g 0 0 $y 0 0 cm /Im0 Do Q\n".toByteArray(Charsets.US_ASCII))
        akis(
            resim,
            "/Type /XObject /Subtype /Image /Width $pikselGenislik /Height $pikselYukseklik /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode ",
            jpeg,
        )
    }

    override fun close() {
        check(yazilan == sayfaSayisi) { "Eksik sayfa: $yazilan/$sayfaSayisi" }
        val xref = c.sayi
        val n = konumlar.size
        val sb = StringBuilder()
        sb.append("xref\n0 ").append(n).append('\n')
        sb.append("0000000000 65535 f \n")
        for (k in 1 until n) sb.append(String.format(Locale.US, "%010d 00000 n \n", konumlar[k]))
        sb.append("trailer\n<< /Size ").append(n).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n")
        c.write(sb.toString().toByteArray(Charsets.US_ASCII))
        c.flush()
    }

    private fun nesne(no: Int, govde: String) {
        konumlar[no] = c.sayi
        c.write("$no 0 obj\n$govde\nendobj\n".toByteArray(Charsets.US_ASCII))
    }

    private fun akis(no: Int, sozluk: String, veri: ByteArray) {
        konumlar[no] = c.sayi
        c.write("$no 0 obj\n<< $sozluk/Length ${veri.size} >>\nstream\n".toByteArray(Charsets.US_ASCII))
        c.write(veri)
        c.write("\nendstream\nendobj\n".toByteArray(Charsets.US_ASCII))
    }

    private fun s(v: Float) = String.format(Locale.US, "%.2f", v)

    private class SayacliCikis(private val ic: OutputStream) : OutputStream() {
        var sayi = 0L
            private set

        override fun write(b: Int) {
            ic.write(b); sayi++
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            ic.write(b, off, len); sayi += len
        }

        override fun flush() = ic.flush()
        override fun close() = ic.close()
    }
}

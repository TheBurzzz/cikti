package com.cikti.app

import com.cikti.app.pdf.JpegPdfYazici
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class JpegPdfTest {
    @Test
    fun xrefKonumlariDogru() {
        val sahteJpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 1, 2, 3, 0xFF.toByte(), 0xD9.toByte())
        val o = ByteArrayOutputStream()
        JpegPdfYazici(o, 2).use {
            it.sayfaEkle(sahteJpeg, 10, 14)
            it.sayfaEkle(sahteJpeg, 10, 14)
        }
        val pdf = o.toByteArray()
        val metin = String(pdf, Charsets.ISO_8859_1)
        assertTrue(metin.startsWith("%PDF-1.4"))
        val xref = metin.substringAfterLast("startxref\n").substringBefore('\n').toInt()
        assertTrue(metin.startsWith("xref\n0 9\n", xref))
        val girdiler = metin.substring(xref).lines().drop(3).take(8)
        girdiler.forEachIndexed { i, satir ->
            assertEquals(20, (satir + "\n").length)
            val konum = satir.substring(0, 10).toInt()
            assertTrue("nesne ${i + 1}", metin.startsWith("${i + 1} 0 obj", konum))
        }
        assertTrue(metin.contains("/Count 2"))
        assertTrue(metin.contains("/Kids [3 0 R 6 0 R]"))
    }
}

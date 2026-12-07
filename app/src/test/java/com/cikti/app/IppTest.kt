package com.cikti.app

import com.cikti.app.yazici.IppCozucu
import com.cikti.app.yazici.IppGrup
import com.cikti.app.yazici.IppIslem
import com.cikti.app.yazici.IppIstek
import com.cikti.app.yazici.IppTur
import com.cikti.app.yazici.YaziciOzellikleri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class IppTest {

    @Test
    fun istekBasligiVeSirasi() {
        val b = IppIstek.standart(IppIslem.GET_PRINTER_ATTRIBUTES, 7, "ipp://192.168.1.5:631/ipp/print")
            .anahtar("requested-attributes", "all", "media-col-database")
            .bitir()
        assertEquals(2, b[0].toInt())
        assertEquals(0, b[1].toInt())
        assertEquals(0x000B, ((b[2].toInt() and 0xFF) shl 8) or (b[3].toInt() and 0xFF))
        assertEquals(7, (b[7].toInt() and 0xFF))
        assertEquals(IppGrup.ISLEM, b[8].toInt())
        assertEquals(IppTur.KARAKTER_SETI, b[9].toInt())
        val metin = String(b, Charsets.ISO_8859_1)
        assertTrue(metin.indexOf("attributes-charset") < metin.indexOf("attributes-natural-language"))
        assertTrue(metin.indexOf("attributes-natural-language") < metin.indexOf("printer-uri"))
        assertEquals(IppGrup.SON, b.last().toInt())
        // İstek kendi çözücümüzle de çözülebilmeli (aynı biçim).
        val c = IppCozucu.coz(b)
        assertEquals(listOf("all", "media-col-database"), c.nitelik("requested-attributes")!!.metinler())
    }

    /** Yazıcı cevabı taklidi: koleksiyon, çözünürlük ve çoklu değerler içerir. */
    private fun ornekCevap(durum: Int = 0): ByteArray {
        val bo = ByteArrayOutputStream()
        val o = DataOutputStream(bo)
        fun deger(tur: Int, ad: String, v: ByteArray) {
            o.writeByte(tur); o.writeShort(ad.length); o.writeBytes(ad); o.writeShort(v.size); o.write(v)
        }
        fun metin(tur: Int, ad: String, v: String) = deger(tur, ad, v.toByteArray())
        fun int(v: Int) = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
        o.writeShort(0x0200); o.writeShort(durum); o.writeInt(1)
        o.writeByte(IppGrup.ISLEM)
        metin(IppTur.KARAKTER_SETI, "attributes-charset", "utf-8")
        metin(IppTur.DIL, "attributes-natural-language", "en")
        o.writeByte(IppGrup.YAZICI)
        metin(IppTur.METIN, "printer-make-and-model", "EPSON L3260 Series")
        deger(IppTur.SECENEK, "printer-state", int(3))
        metin(IppTur.ANAHTAR, "printer-state-reasons", "none")
        metin(IppTur.MIME, "document-format-supported", "application/octet-stream")
        metin(IppTur.MIME, "", "image/pwg-raster")
        metin(IppTur.MIME, "", "image/urf")
        metin(IppTur.MIME, "", "image/jpeg")
        // media-col-database: iç içe koleksiyon
        deger(IppTur.KOLEKSIYON_BASI, "media-col-database", ByteArray(0))
        metin(IppTur.UYE_ADI, "", "media-size")
        deger(IppTur.KOLEKSIYON_BASI, "", ByteArray(0))
        metin(IppTur.UYE_ADI, "", "x-dimension"); deger(IppTur.TAMSAYI, "", int(21000))
        metin(IppTur.UYE_ADI, "", "y-dimension"); deger(IppTur.TAMSAYI, "", int(29700))
        deger(IppTur.KOLEKSIYON_SONU, "", ByteArray(0))
        deger(IppTur.KOLEKSIYON_SONU, "", ByteArray(0))
        val c360 = int(360) + int(360) + byteArrayOf(3)
        val c720 = int(720) + int(720) + byteArrayOf(3)
        deger(IppTur.COZUNURLUK, "pwg-raster-document-resolution-supported", c360)
        deger(IppTur.COZUNURLUK, "", c720)
        metin(IppTur.ANAHTAR, "pwg-raster-document-type-supported", "srgb_8")
        metin(IppTur.ANAHTAR, "", "sgray_8")
        metin(IppTur.ANAHTAR, "print-color-mode-supported", "auto")
        metin(IppTur.ANAHTAR, "", "monochrome")
        metin(IppTur.ANAHTAR, "", "color")
        metin(IppTur.ANAHTAR, "compression-supported", "none")
        metin(IppTur.ANAHTAR, "", "gzip")
        metin(IppTur.ANAHTAR, "media-supported", "iso_a4_210x297mm")
        metin(IppTur.ANAHTAR, "", "na_letter_8.5x11in")
        deger(IppTur.SECENEK, "print-quality-supported", int(3))
        deger(IppTur.SECENEK, "", int(4))
        deger(IppTur.SECENEK, "", int(5))
        o.writeByte(IppGrup.SON)
        return bo.toByteArray()
    }

    @Test
    fun yaziciOzellikleriCozulur() {
        val y = IppCozucu.coz(ornekCevap())
        assertTrue(y.basarili)
        val oz = YaziciOzellikleri.coz(y)
        assertEquals("EPSON L3260 Series", oz.model)
        assertEquals(3, oz.durum)
        assertTrue(oz.durumNedenleri.isEmpty())
        assertTrue(oz.pwgVar)
        assertFalse(oz.pdfVar)
        assertEquals(listOf(360, 720), oz.pwgCozunurlukler)
        assertEquals(360, oz.pwgCozunurluk())
        assertFalse(oz.pwgRenkli(false))
        assertTrue(oz.pwgRenkli(true))
        assertEquals("monochrome", oz.renkModu(false))
        assertEquals("color", oz.renkModu(true))
        assertTrue("gzip" in oz.sikistirmalar)
        assertTrue("iso_a4_210x297mm" in oz.kagitlar)
        assertEquals(listOf(3, 4, 5), oz.kaliteler)
        assertNull(oz.sorun())
        // Koleksiyondan sonra gelen nitelikler kaybolmamalı.
        assertEquals(listOf("srgb_8", "sgray_8"), oz.pwgTurler)
    }

    @Test
    fun hataDurumuVeSorun() {
        val y = IppCozucu.coz(ornekCevap(0x0507))
        assertFalse(y.basarili)
        val oz = YaziciOzellikleri.coz(y).copy(durumNedenleri = listOf("media-empty-error"))
        assertEquals("Yazıcıda kâğıt yok", oz.sorun())
        assertNull(oz.copy(durumNedenleri = listOf("marker-supply-low-warning")).sorun())
    }
}

package com.cikti.app

import com.cikti.app.yazici.PwgBaslik
import com.cikti.app.yazici.PwgSatirKodlayici
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.random.Random

class PwgRasterTest {

    /** Kodlayıcıdan bağımsız, PWG 5102.4'e göre yazılmış çözücü. */
    private fun coz(veri: ByteArray, genislik: Int, bp: Int, satirSayisi: Int): List<ByteArray> {
        val satirlar = mutableListOf<ByteArray>()
        var i = 0
        while (satirlar.size < satirSayisi) {
            val tekrar = (veri[i++].toInt() and 0xFF) + 1
            val satir = ByteArray(genislik * bp)
            var x = 0
            while (x < genislik) {
                val k = veri[i++].toInt() and 0xFF
                when {
                    k <= 127 -> {
                        val n = k + 1
                        repeat(n) { System.arraycopy(veri, i, satir, (x + it) * bp, bp) }
                        i += bp
                        x += n
                    }
                    k == 128 -> error("128 kullanılmamalı")
                    else -> {
                        val n = 257 - k
                        System.arraycopy(veri, i, satir, x * bp, n * bp)
                        i += n * bp
                        x += n
                    }
                }
            }
            assertEquals("satır taşması", genislik, x)
            repeat(tekrar) { satirlar += satir.copyOf() }
        }
        assertEquals("artık veri", veri.size, i)
        return satirlar
    }

    private fun dene(genislik: Int, bp: Int, satirlar: List<ByteArray>) {
        val o = ByteArrayOutputStream()
        val k = PwgSatirKodlayici(o, genislik, bp)
        satirlar.forEach { k.satir(it) }
        k.bitir()
        val cozulen = coz(o.toByteArray(), genislik, bp, satirlar.size)
        assertEquals(satirlar.size, cozulen.size)
        satirlar.indices.forEach { assertArrayEquals("satır $it", satirlar[it], cozulen[it]) }
    }

    @Test
    fun griKarisikSatirlar() {
        val r = Random(7)
        val g = 1000
        val satirlar = mutableListOf<ByteArray>()
        repeat(40) { satirlar += ByteArray(g) { 255.toByte() } }                 // boş satırlar (tekrar)
        repeat(300) { satirlar += ByteArray(g) { 255.toByte() } }                // 256'dan uzun tekrar
        repeat(20) { satirlar += ByteArray(g) { r.nextInt(256).toByte() } }       // gürültü (düz)
        repeat(20) {
            satirlar += ByteArray(g) { x -> if ((x / 37) % 2 == 0) 0 else 255.toByte() } // uzun koşular
        }
        satirlar += ByteArray(g) { x -> (x % 3).toByte() }                          // kısa desen
        satirlar += ByteArray(g) { x -> if (x == g - 1) 1 else 0 }                  // son piksel tek
        satirlar += ByteArray(g) { x -> if (x % 2 == 0) 5 else 6 }                  // hiç tekrar yok
        dene(g, 1, satirlar)
    }

    @Test
    fun renkliSatirlar() {
        val r = Random(3)
        val g = 517
        val satirlar = List(60) { s ->
            ByteArray(g * 3) { i -> if (s % 3 == 0) 255.toByte() else if (s % 3 == 1) ((i / 3 / 50) * 20).toByte() else r.nextInt(256).toByte() }
        }
        dene(g, 3, satirlar)
    }

    @Test
    fun tekPikselGenislik() {
        dene(1, 1, List(5) { byteArrayOf(it.toByte()) })
        dene(2, 3, List(3) { ByteArray(6) { 9 } })
    }

    @Test
    fun baslikAlanlari() {
        val (g, y) = PwgBaslik.a4Piksel(360)
        assertEquals(2976, g)
        assertEquals(4209, y)
        val b = PwgBaslik(360, g, y, renkli = false, toplamSayfa = 4).bayt()
        assertEquals(1796, b.size)
        val bb = ByteBuffer.wrap(b)
        assertEquals("PwgRaster", String(b, 0, 9, Charsets.US_ASCII))
        assertEquals(0, b[9].toInt())
        assertEquals(360, bb.getInt(276))
        assertEquals(360, bb.getInt(280))
        assertEquals(595, bb.getInt(352))
        assertEquals(842, bb.getInt(356))
        assertEquals(g, bb.getInt(372))
        assertEquals(y, bb.getInt(376))
        assertEquals(8, bb.getInt(384))
        assertEquals(8, bb.getInt(388))
        assertEquals(g, bb.getInt(392))
        assertEquals(18, bb.getInt(400))
        assertEquals(1, bb.getInt(420))
        assertEquals(4, bb.getInt(452))
        assertEquals("iso_a4_210x297mm", String(b, 1732, 16, Charsets.US_ASCII))
        val renkli = ByteBuffer.wrap(PwgBaslik(300, 2480, 3507, renkli = true, toplamSayfa = 1).bayt())
        assertEquals(24, renkli.getInt(388))
        assertEquals(2480 * 3, renkli.getInt(392))
        assertEquals(19, renkli.getInt(400))
        assertEquals(3, renkli.getInt(420))
    }
}

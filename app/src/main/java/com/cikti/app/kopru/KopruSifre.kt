package com.cikti.app.kopru

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Telefon ile iş bilgisayarındaki Çıktı Alıcı arasındaki şifreli kanal (ntfy.sh üzerinden).
 * Eşleştirmede QR ile gelen 32 baytlık gizli anahtardan HMAC-SHA256 ile türetilir:
 * konu ("cikti-konu"), AES-256 anahtarı ("cikti-sifre"), doğrulama anahtarı ("cikti-dogrulama").
 * Bilgisayardaki bilgisayar/src/Kopru/Sifre.cs ile birebir aynı olmalı.
 */
class Anahtarlar(gizli: ByteArray) {
    val gizli: ByteArray = gizli.copyOf()
    val sifre: ByteArray = hmac(this.gizli, "cikti-sifre")
    val dogrulama: ByteArray = hmac(this.gizli, "cikti-dogrulama")
    val konu: String = "ck-" + Taban32.kodla(hmac(this.gizli, "cikti-konu")).substring(0, 26)
    val yanitKonusu: String get() = "$konu-y"

    init {
        require(gizli.size == 32) { "Gizli anahtar 32 bayt olmalı" }
    }

    fun qrMetni(): String = QR_ONEKI + Taban64Url.kodla(gizli)

    companion object {
        const val QR_ONEKI = "CIKTI1:"

        fun qrdanOku(metin: String?): Anahtarlar? {
            if (metin == null || !metin.startsWith(QR_ONEKI)) return null
            val g = runCatching { Taban64Url.coz(metin.substring(QR_ONEKI.length).trim()) }.getOrNull() ?: return null
            return if (g.size == 32) Anahtarlar(g) else null
        }

        fun hmac(anahtar: ByteArray, metin: String): ByteArray =
            Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(anahtar, "HmacSHA256")) }
                .doFinal(metin.toByteArray(Charsets.UTF_8))
    }
}

class ZarfHatasi(mesaj: String) : Exception(mesaj)

/** Şifreli zarf: [1] + IV(16) + AES-256-CBC(PKCS7) + HMAC-SHA256(önceki her şey). */
object Zarf {
    const val SURUM: Byte = 1
    private val rastgele = SecureRandom()

    fun kapat(a: Anahtarlar, acik: ByteArray, iv: ByteArray = ByteArray(16).also { rastgele.nextBytes(it) }): ByteArray {
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(a.sifre, "AES"), IvParameterSpec(iv))
        val sifreli = c.doFinal(acik)
        val govde = ByteArray(1 + 16 + sifreli.size)
        govde[0] = SURUM
        System.arraycopy(iv, 0, govde, 1, 16)
        System.arraycopy(sifreli, 0, govde, 17, sifreli.size)
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(a.dogrulama, "HmacSHA256")) }
        return govde + mac.doFinal(govde)
    }

    fun ac(a: Anahtarlar, zarf: ByteArray): ByteArray {
        if (zarf.size < 1 + 16 + 16 + 32 || zarf[0] != SURUM) throw ZarfHatasi("tanınmayan zarf")
        val govde = zarf.size - 32
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(a.dogrulama, "HmacSHA256")) }
        mac.update(zarf, 0, govde)
        if (!MessageDigest.isEqual(mac.doFinal(), zarf.copyOfRange(govde, zarf.size))) throw ZarfHatasi("zarf doğrulanamadı")
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(a.sifre, "AES"), IvParameterSpec(zarf, 1, 16))
        return c.doFinal(zarf, 17, govde - 17)
    }
}

/** Paket: 4 bayt başlık uzunluğu + başlık JSON (UTF-8) + her parça için 4 bayt uzunluk + veri. */
class Paket(val baslik: JSONObject, val parcalar: List<ByteArray> = emptyList()) {
    fun yaz(): ByteArray {
        val o = ByteArrayOutputStream()
        val b = baslik.toString().toByteArray(Charsets.UTF_8)
        o.write(uzunluk(b.size))
        o.write(b)
        for (p in parcalar) {
            o.write(uzunluk(p.size))
            o.write(p)
        }
        return o.toByteArray()
    }

    companion object {
        private fun uzunluk(n: Int) = ByteBuffer.allocate(4).putInt(n).array()

        fun oku(v: ByteArray): Paket {
            val b = ByteBuffer.wrap(v)
            fun uz(): Int {
                if (b.remaining() < 4) throw ZarfHatasi("paket kısa")
                val n = b.int
                if (n < 0 || n > b.remaining()) throw ZarfHatasi("paket uzunluğu geçersiz")
                return n
            }
            val bu = uz()
            val baslik = JSONObject(String(v, b.position(), bu, Charsets.UTF_8))
            b.position(b.position() + bu)
            val parcalar = mutableListOf<ByteArray>()
            while (b.hasRemaining()) {
                val n = uz()
                parcalar += ByteArray(n).also { b.get(it) }
            }
            return Paket(baslik, parcalar)
        }
    }
}

object Taban32 {
    private const val ALFABE = "abcdefghijklmnopqrstuvwxyz234567"

    fun kodla(v: ByteArray): String {
        val sb = StringBuilder()
        var tampon = 0
        var bit = 0
        for (x in v) {
            tampon = (tampon shl 8) or (x.toInt() and 0xFF)
            bit += 8
            while (bit >= 5) {
                sb.append(ALFABE[(tampon shr (bit - 5)) and 31])
                bit -= 5
            }
        }
        if (bit > 0) sb.append(ALFABE[(tampon shl (5 - bit)) and 31])
        return sb.toString()
    }
}

object Taban64Url {
    fun kodla(v: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(v)
    fun coz(s: String): ByteArray = Base64.getUrlDecoder().decode(s)
}

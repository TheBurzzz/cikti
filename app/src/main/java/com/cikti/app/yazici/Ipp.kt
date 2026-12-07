package com.cikti.app.yazici

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.BufferUnderflowException
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** IPP/2.0 (RFC 8010, 8011) için gereken kadar kodlayıcı ve çözücü. */
object IppIslem {
    const val PRINT_JOB = 0x0002
    const val GET_JOB_ATTRIBUTES = 0x0009
    const val GET_PRINTER_ATTRIBUTES = 0x000B
}

object IppGrup {
    const val ISLEM = 0x01
    const val IS = 0x02
    const val SON = 0x03
    const val YAZICI = 0x04
    const val DESTEKLENMEYEN = 0x05
}

object IppTur {
    const val DESTEKLENMIYOR = 0x10
    const val BILINMIYOR = 0x12
    const val DEGER_YOK = 0x13
    const val TAMSAYI = 0x21
    const val MANTIKSAL = 0x22
    const val SECENEK = 0x23
    const val OKTET = 0x30
    const val TARIH = 0x31
    const val COZUNURLUK = 0x32
    const val ARALIK = 0x33
    const val KOLEKSIYON_BASI = 0x34
    const val DILLI_METIN = 0x35
    const val DILLI_AD = 0x36
    const val KOLEKSIYON_SONU = 0x37
    const val METIN = 0x41
    const val AD = 0x42
    const val ANAHTAR = 0x44
    const val URI = 0x45
    const val URI_SEMASI = 0x46
    const val KARAKTER_SETI = 0x47
    const val DIL = 0x48
    const val MIME = 0x49
    const val UYE_ADI = 0x4A

    val METINSEL = setOf(METIN, AD, ANAHTAR, URI, URI_SEMASI, KARAKTER_SETI, DIL, MIME, UYE_ADI)
}

class IppHatasi(mesaj: String) : Exception(mesaj)

class IppIstek(islem: Int, istekNo: Int) {
    private val bayt = ByteArrayOutputStream()
    private val cikis = DataOutputStream(bayt)

    init {
        cikis.writeByte(2)
        cikis.writeByte(0)
        cikis.writeShort(islem)
        cikis.writeInt(istekNo)
    }

    fun grup(etiket: Int) = apply { cikis.writeByte(etiket) }

    fun nitelik(tur: Int, ad: String, degerler: List<ByteArray>) = apply {
        degerler.forEachIndexed { i, deger ->
            val adBayt = if (i == 0) ad.toByteArray(Charsets.UTF_8) else ByteArray(0)
            cikis.writeByte(tur)
            cikis.writeShort(adBayt.size)
            cikis.write(adBayt)
            cikis.writeShort(deger.size)
            cikis.write(deger)
        }
    }

    private fun metinsel(tur: Int, ad: String, degerler: Array<out String>) =
        nitelik(tur, ad, degerler.map { it.toByteArray(Charsets.UTF_8) })

    fun anahtar(ad: String, vararg degerler: String) = metinsel(IppTur.ANAHTAR, ad, degerler)
    fun isim(ad: String, deger: String) = metinsel(IppTur.AD, ad, arrayOf(deger))
    fun mime(ad: String, deger: String) = metinsel(IppTur.MIME, ad, arrayOf(deger))
    fun uri(ad: String, deger: String) = metinsel(IppTur.URI, ad, arrayOf(deger))
    fun karakterSeti(ad: String, deger: String) = metinsel(IppTur.KARAKTER_SETI, ad, arrayOf(deger))
    fun dil(ad: String, deger: String) = metinsel(IppTur.DIL, ad, arrayOf(deger))
    fun tamsayi(ad: String, deger: Int) = nitelik(IppTur.TAMSAYI, ad, listOf(int(deger)))
    fun secenek(ad: String, deger: Int) = nitelik(IppTur.SECENEK, ad, listOf(int(deger)))
    fun mantiksal(ad: String, deger: Boolean) = nitelik(IppTur.MANTIKSAL, ad, listOf(byteArrayOf(if (deger) 1 else 0)))

    fun bitir(): ByteArray {
        cikis.writeByte(IppGrup.SON)
        cikis.flush()
        return bayt.toByteArray()
    }

    companion object {
        private fun int(v: Int) = ByteBuffer.allocate(4).putInt(v).array()

        /** İşlem grubunu RFC 8011'in istediği sırayla açar: charset, dil, printer-uri. */
        fun standart(islem: Int, istekNo: Int, yaziciUri: String): IppIstek =
            IppIstek(islem, istekNo)
                .grup(IppGrup.ISLEM)
                .karakterSeti("attributes-charset", "utf-8")
                .dil("attributes-natural-language", "en")
                .uri("printer-uri", yaziciUri)
    }
}

data class Cozunurluk(val x: Int, val y: Int, val birim: Int) {
    /** Nokta/inç; birim 4 (nokta/cm) ise çevrilir. */
    val dpi: Int get() = if (birim == 4) (x * 2.54).roundToInt() else x
}

class IppDeger(val tur: Int, val ham: ByteArray) {
    val metin: String get() = String(ham, Charsets.UTF_8)
    val tamsayi: Int get() = if (ham.size >= 4) ByteBuffer.wrap(ham).int else 0
    val mantiksal: Boolean get() = ham.isNotEmpty() && ham[0].toInt() != 0
    fun cozunurluk(): Cozunurluk? {
        if (tur != IppTur.COZUNURLUK || ham.size < 9) return null
        val b = ByteBuffer.wrap(ham)
        return Cozunurluk(b.int, b.int, b.get().toInt())
    }
}

class IppNitelik(val ad: String) {
    val degerler = mutableListOf<IppDeger>()
    fun metinler(): List<String> = degerler.filter { it.tur in IppTur.METINSEL }.map { it.metin }
    fun tamsayilar(): List<Int> = degerler.filter { it.tur == IppTur.TAMSAYI || it.tur == IppTur.SECENEK }.map { it.tamsayi }
}

class IppNitelikGrubu(val etiket: Int) {
    val nitelikler = LinkedHashMap<String, IppNitelik>()
}

class IppYanit(
    val surum: Int,
    val durum: Int,
    val istekNo: Int,
    val gruplar: List<IppNitelikGrubu>,
) {
    /** successful-ok … successful-ok-* (0x0000–0x00FF). */
    val basarili: Boolean get() = durum in 0x0000..0x00FF

    fun nitelik(ad: String): IppNitelik? = gruplar.firstNotNullOfOrNull { it.nitelikler[ad] }
    fun nitelik(grup: Int, ad: String): IppNitelik? =
        gruplar.filter { it.etiket == grup }.firstNotNullOfOrNull { it.nitelikler[ad] }
}

object IppCozucu {
    fun coz(veri: ByteArray): IppYanit {
        if (veri.size < 9) throw IppHatasi("Yazıcının cevabı eksik geldi")
        val b = ByteBuffer.wrap(veri)
        try {
            val ana = b.get().toInt() and 0xFF
            val alt = b.get().toInt() and 0xFF
            val durum = b.short.toInt() and 0xFFFF
            val istekNo = b.int
            val gruplar = mutableListOf<IppNitelikGrubu>()
            var grup: IppNitelikGrubu? = null
            var son: IppNitelik? = null
            while (b.hasRemaining()) {
                val etiket = b.get().toInt() and 0xFF
                if (etiket == IppGrup.SON) break
                if (etiket < 0x10) {
                    grup = IppNitelikGrubu(etiket).also { gruplar += it }
                    son = null
                    continue
                }
                val ad = String(oku(b, b.short.toInt() and 0xFFFF), Charsets.UTF_8)
                val deger = oku(b, b.short.toInt() and 0xFFFF)
                if (etiket == IppTur.KOLEKSIYON_BASI) koleksiyonuAtla(b)
                val g = grup ?: IppNitelikGrubu(IppGrup.ISLEM).also { gruplar += it; grup = it }
                if (ad.isNotEmpty()) son = IppNitelik(ad).also { g.nitelikler[ad] = it }
                son?.degerler?.add(IppDeger(etiket, deger))
            }
            return IppYanit(ana * 10 + alt, durum, istekNo, gruplar)
        } catch (e: BufferUnderflowException) {
            throw IppHatasi("Yazıcının cevabı bozuk geldi")
        } catch (e: IllegalArgumentException) {
            throw IppHatasi("Yazıcının cevabı bozuk geldi")
        }
    }

    private fun oku(b: ByteBuffer, n: Int): ByteArray {
        if (b.remaining() < n) throw BufferUnderflowException()
        return ByteArray(n).also { b.get(it) }
    }

    /** Koleksiyon üyelerini (iç içe olanlar dahil) atlar; şimdilik içerikleri kullanılmıyor. */
    private fun koleksiyonuAtla(b: ByteBuffer) {
        var derinlik = 1
        while (derinlik > 0) {
            val etiket = b.get().toInt() and 0xFF
            oku(b, b.short.toInt() and 0xFFFF)
            oku(b, b.short.toInt() and 0xFFFF)
            when (etiket) {
                IppTur.KOLEKSIYON_BASI -> derinlik++
                IppTur.KOLEKSIYON_SONU -> derinlik--
            }
        }
    }

    fun durumAdi(kod: Int): String = when (kod) {
        0x0400 -> "hatalı istek"
        0x0401 -> "izin yok"
        0x0403 -> "erişim yok"
        0x0406 -> "bulunamadı"
        0x040A -> "belge biçimi desteklenmiyor"
        0x040B -> "ayar desteklenmiyor"
        0x040F -> "sıkıştırma desteklenmiyor"
        0x0410 -> "sıkıştırma hatası"
        0x0411 -> "belge biçimi hatası"
        0x0500 -> "yazıcı iç hatası"
        0x0506 -> "yazıcı iş kabul etmiyor"
        0x0507 -> "yazıcı meşgul"
        else -> "kod 0x%04X".format(kod)
    }
}

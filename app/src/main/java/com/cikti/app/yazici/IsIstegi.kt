package com.cikti.app.yazici

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.util.zip.GZIPOutputStream

/** Yazdırma işinin Android'den bağımsız parçaları: Print-Job isteği ve PWG iş dosyası. */
object IsIstegi {
    /** Yazıcı bu durumlardan birini döndürürse iş, sıkıştırmasız ve ek ayarsız bir kez daha denenir. */
    val YENIDEN_DENE = setOf(0x0400, 0x040B, 0x040F, 0x0410, 0x0411)

    fun yazdir(
        istemci: IppIstemci,
        oz: YaziciOzellikleri,
        isAdi: String,
        format: String,
        gzip: Boolean,
        renkli: Boolean,
        olcek: String?,
        tam: Boolean,
    ): ByteArray {
        val istek = istemci.yeniIstek(IppIslem.PRINT_JOB)
            .isim("job-name", isAdi.take(100).ifBlank { "Cikti" })
            .mime("document-format", format)
        if (gzip) istek.anahtar("compression", "gzip")
        if (tam) {
            istek.grup(IppGrup.IS)
            if ("iso_a4_210x297mm" in oz.kagitlar) istek.anahtar("media", "iso_a4_210x297mm")
            oz.renkModu(renkli)?.let { istek.anahtar("print-color-mode", it) }
            if (4 in oz.kaliteler) istek.secenek("print-quality", 4)
            if (olcek != null && olcek in oz.olcekler) istek.anahtar("print-scaling", olcek)
        }
        return istek.bitir()
    }

    /** "RaS2" + her kopya için sırayla bütün sayfalar (başlık + kodlanmış satırlar). */
    fun pwgBirlestir(hedef: File, baslik: PwgBaslik, parcalar: List<File>, kopya: Int, gzip: Boolean): File {
        val ham = BufferedOutputStream(FileOutputStream(hedef), 1 shl 16)
        val o: OutputStream = if (gzip) GZIPOutputStream(ham, 1 shl 16) else ham
        o.use { c ->
            c.write(PwgBaslik.SENKRON)
            val b = baslik.bayt()
            repeat(kopya) {
                parcalar.forEach { p ->
                    c.write(b)
                    p.inputStream().use { it.copyTo(c, 1 shl 16) }
                }
            }
        }
        return hedef
    }
}

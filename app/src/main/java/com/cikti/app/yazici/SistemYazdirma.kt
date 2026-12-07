package com.cikti.app.yazici

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import com.cikti.app.Ayarlar
import com.cikti.app.belge.Sayfa
import com.cikti.app.pdf.JpegPdfYazici
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Yedek yol: sayfaları önce dikey A4'e oturtup tek yönlü bir PDF yapar, sonra telefonun kendi
 * yazdırma ekranını açar. Bütün sayfalar dikey olduğu için orada da yön karışmaz.
 */
object SistemYazdirma {

    /** Cizim.kilit tutulurken, Cizim.dispatcher üzerinde çağrılmalı. */
    fun pdfHazirla(context: Context, sayfalar: List<Sayfa>, ayarlar: Ayarlar, ilerleme: (Int, Int) -> Unit): File {
        val f = File(context.cacheDir, "yedek/Cikti.pdf").apply { parentFile?.mkdirs(); delete() }
        BufferedOutputStream(FileOutputStream(f)).use { o ->
            JpegPdfYazici(o, sayfalar.size).use { pdf ->
                sayfalar.forEachIndexed { i, s ->
                    ilerleme(i + 1, sayfalar.size)
                    val j = TamSayfa.jpeg(s, 200, ayarlar)
                    pdf.sayfaEkle(j.veri, j.genislik, j.yukseklik)
                }
            }
        }
        return f
    }

    fun baslat(activity: Activity, pdf: File, ad: String, renkli: Boolean) {
        val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val ozellik = PrintAttributes.Builder()
            .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
            .setColorMode(if (renkli) PrintAttributes.COLOR_MODE_COLOR else PrintAttributes.COLOR_MODE_MONOCHROME)
            .build()
        val dosyaAdi = if (ad.endsWith(".pdf", ignoreCase = true)) ad else "$ad.pdf"
        pm.print(dosyaAdi, Adaptor(pdf, dosyaAdi), ozellik)
    }

    private class Adaptor(private val dosya: File, private val ad: String) : PrintDocumentAdapter() {
        override fun onLayout(
            eski: PrintAttributes?,
            yeni: PrintAttributes,
            iptal: CancellationSignal?,
            geri: LayoutResultCallback,
            ek: Bundle?,
        ) {
            if (iptal?.isCanceled == true) {
                geri.onLayoutCancelled()
                return
            }
            val bilgi = PrintDocumentInfo.Builder(ad)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .build()
            geri.onLayoutFinished(bilgi, eski != yeni)
        }

        override fun onWrite(
            sayfalar: Array<out PageRange>,
            hedef: ParcelFileDescriptor,
            iptal: CancellationSignal?,
            geri: WriteResultCallback,
        ) {
            try {
                FileInputStream(dosya).use { g -> FileOutputStream(hedef.fileDescriptor).use { c -> g.copyTo(c) } }
                geri.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                geri.onWriteFailed(e.message)
            }
        }
    }
}

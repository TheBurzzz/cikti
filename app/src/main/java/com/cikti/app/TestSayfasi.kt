package com.cikti.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.File

/** Biri dikey biri yatay iki sayfalık deneme PDF'i: yönler kâğıtta doğru mu, bakmak için. */
object TestSayfasi {
    fun olustur(context: Context): File {
        val belge = PdfDocument()
        try {
            val s1 = belge.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
            ciz(s1.canvas, 595f, 842f, "DİKEY SAYFA")
            belge.finishPage(s1)
            val s2 = belge.startPage(PdfDocument.PageInfo.Builder(842, 595, 2).create())
            ciz(s2.canvas, 842f, 595f, "YATAY SAYFA")
            belge.finishPage(s2)
            val f = File(context.cacheDir, "test/Cikti test sayfasi.pdf").apply { parentFile?.mkdirs() }
            f.outputStream().use { belge.writeTo(it) }
            return f
        } finally {
            belge.close()
        }
    }

    private fun ciz(c: Canvas, g: Float, y: Float, baslik: String) {
        val cizgi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 3f
            color = Color.BLACK
        }
        val dolgu = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        val yazi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        c.drawRect(18f, 18f, g - 18f, y - 18f, cizgi)
        val ok = Path().apply {
            moveTo(g / 2f, 46f)
            lineTo(g / 2f - 36f, 100f)
            lineTo(g / 2f + 36f, 100f)
            close()
        }
        c.drawPath(ok, dolgu)
        c.drawRect(g / 2f - 11f, 98f, g / 2f + 11f, 170f, dolgu)
        yazi.textSize = 26f
        c.drawText("ÜST", g / 2f, 205f, yazi)
        yazi.textSize = 54f
        c.drawText(baslik, g / 2f, y / 2f + 20f, yazi)
        yazi.textSize = 20f
        yazi.typeface = Typeface.DEFAULT
        c.drawText("Çıktı deneme sayfası", g / 2f, y - 44f, yazi)
    }
}

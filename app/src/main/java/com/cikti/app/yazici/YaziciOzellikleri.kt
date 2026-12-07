package com.cikti.app.yazici

/** Yazıcının Get-Printer-Attributes cevabından bize gerekenler. */
data class YaziciOzellikleri(
    val model: String?,
    val uuid: String?,
    val durum: Int?,
    val durumNedenleri: List<String>,
    val formatlar: List<String>,
    val pwgCozunurlukler: List<Int>,
    val pwgTurler: List<String>,
    val renkModlari: List<String>,
    val sikistirmalar: List<String>,
    val kagitlar: List<String>,
    val kaliteler: List<Int>,
    val olcekler: List<String>,
) {
    val pwgVar: Boolean
        get() = "image/pwg-raster" in formatlar && pwgCozunurlukler.isNotEmpty() &&
            pwgTurler.any { it == "sgray_8" || it == "srgb_8" }
    val pdfVar: Boolean get() = "application/pdf" in formatlar
    val jpegVar: Boolean get() = "image/jpeg" in formatlar

    /** 300 dpi ya da üstündeki en düşük çözünürlük (Epson'larda genelde 360). */
    fun pwgCozunurluk(): Int {
        val l = pwgCozunurlukler.sorted()
        return l.firstOrNull { it >= 300 } ?: l.last()
    }

    /** Raster renkli mi gönderilmeli? Siyah-beyaz istenip sgray_8 yoksa sRGB gönderilir. */
    fun pwgRenkli(renkliIstendi: Boolean): Boolean = when {
        renkliIstendi && "srgb_8" in pwgTurler -> true
        "sgray_8" in pwgTurler -> false
        else -> true
    }

    fun renkModu(renkliIstendi: Boolean): String? {
        if (renkModlari.isEmpty()) return null
        return if (renkliIstendi) {
            listOf("color", "auto").firstOrNull { it in renkModlari }
        } else {
            listOf("monochrome", "process-monochrome", "auto-monochrome").firstOrNull { it in renkModlari }
        }
    }

    /** Yazıcıyı durduran bir sorun varsa kısa Türkçe açıklaması. */
    fun sorun(): String? {
        for (ham in durumNedenleri) {
            val n = ham.removeSuffix("-error").removeSuffix("-warning").removeSuffix("-report")
            val hataMi = ham.endsWith("-error") || n == ham
            val mesaj = when (n) {
                "media-empty", "media-needed" -> "Yazıcıda kâğıt yok"
                "media-jam" -> "Yazıcıda kâğıt sıkışmış"
                "door-open", "cover-open", "interlock-open" -> "Yazıcının kapağı açık"
                "marker-supply-empty" -> "Mürekkep bitmiş"
                "marker-waste-full" -> "Yazıcının atık mürekkep haznesi dolu"
                "offline", "shutdown" -> "Yazıcı çevrimdışı"
                "paused" -> "Yazıcı duraklatılmış"
                else -> null
            }
            if (mesaj != null && hataMi) return mesaj
        }
        return null
    }

    companion object {
        fun coz(y: IppYanit): YaziciOzellikleri {
            fun metinler(ad: String) = y.nitelik(ad)?.metinler() ?: emptyList()
            fun sayilar(ad: String) = y.nitelik(ad)?.tamsayilar() ?: emptyList()
            return YaziciOzellikleri(
                model = metinler("printer-make-and-model").firstOrNull()?.trim(),
                uuid = metinler("printer-uuid").firstOrNull(),
                durum = sayilar("printer-state").firstOrNull(),
                durumNedenleri = metinler("printer-state-reasons").filter { it != "none" },
                formatlar = metinler("document-format-supported"),
                pwgCozunurlukler = y.nitelik("pwg-raster-document-resolution-supported")?.degerler
                    ?.mapNotNull { it.cozunurluk()?.takeIf { c -> c.x == c.y }?.dpi } ?: emptyList(),
                pwgTurler = metinler("pwg-raster-document-type-supported"),
                renkModlari = metinler("print-color-mode-supported"),
                sikistirmalar = metinler("compression-supported"),
                kagitlar = metinler("media-supported"),
                kaliteler = sayilar("print-quality-supported"),
                olcekler = metinler("print-scaling-supported"),
            )
        }
    }
}

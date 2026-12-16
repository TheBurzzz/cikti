package com.cikti.app.tarama

/**
 * Grup klasörü adları: yazılan adla aynı gruba ait görünen klasörleri bulur ve yeni klasör için ad önerir (saf Kotlin).
 * Ofiste aynı grubun sonraki üretimleri numarayla ("SIRENA2", "SIRENA 3", "SOFT BASICS - 2") ya da
 * tarihle ("ANNEMONE 3.06.2026") ayrılıyor; bunların hepsi aynı kökten sayılır. Harf ve Türkçe harf farkı gözetilmez.
 */
object GrupAdi {
    /** Sondaki tarih: "ANNEMONE 3.06.2026". */
    private val TARIH = Regex("""^(.*\p{L}.*?)[\s\-_]*\d{1,2}[./]\d{1,2}[./]\d{2,4}$""")

    /** Sondaki 1-2 haneli numara: "SIRENA2", "SIRENA 3", "SOFT BASICS - 2", "SIRENA (4)". Kod gibi adlar ("25-002") hariç. */
    private val NUMARA = Regex("""^(.*\p{L}.*?)[\s\-_]*\(?(?<!\d)(\d{1,2})\)?$""")

    /** Tekrar numarası olarak sayılan en büyük sayı (daha büyükler ölçü ya da kod olabilir: "TILDA 28-30"). */
    private const val EN_BUYUK_NUMARA = 20

    /** Adın sondaki numara ya da tarih atılmış hali (yazıldığı gibi). */
    fun govde(ad: String): String {
        val a = ad.trim()
        TARIH.matchEntire(a)?.let { return it.groupValues[1].trim() }
        NUMARA.matchEntire(a)?.let { m ->
            val n = m.groupValues[2].toInt()
            if (n in 1..EN_BUYUK_NUMARA) return m.groupValues[1].trim()
        }
        return a
    }

    /** Karşılaştırma kökü. */
    fun kok(ad: String): String = TaramaSayfasi.katla(govde(ad))

    /** Sondaki tekrar numarası; yoksa null ("SIRENA" ve tarihli adlar ilk sayılır). */
    fun numara(ad: String): Int? {
        val a = ad.trim()
        if (TARIH.matchEntire(a) != null) return null
        val m = NUMARA.matchEntire(a) ?: return null
        return m.groupValues[2].toInt().takeIf { it in 1..EN_BUYUK_NUMARA }
    }

    /** [mevcut] klasörlerden [ad] ile aynı gruba ait görünenler (tam aynısı başta, sonra numara sırasıyla). */
    fun benzerler(ad: String, mevcut: List<String>): List<String> {
        val k = kok(ad)
        if (k.isEmpty()) return emptyList()
        val tam = TaramaSayfasi.katla(ad.trim())
        return mevcut.filter { kok(it) == k }
            .sortedWith(compareBy<String> { TaramaSayfasi.katla(it) != tam }.thenBy { numara(it) ?: 1 }.thenBy { it })
    }

    /** Bu adda tam olarak (harf farkı gözetmeden) klasör var mı. */
    fun var_(ad: String, mevcut: List<String>): Boolean {
        val tam = TaramaSayfasi.katla(ad.trim())
        return tam.isNotEmpty() && mevcut.any { TaramaSayfasi.katla(it) == tam }
    }

    /**
     * Yeni klasör için ad: yazılan ad boştaysa o; doluysa kökün sıradaki numarası ("SIRENA 4"), var olan klasörün
     * yazılışıyla. Önerilen ad hiçbir klasörle çakışmaz.
     */
    fun yeniAd(ad: String, mevcut: List<String>): String {
        val a = ad.trim()
        if (!var_(a, mevcut)) return a
        val benzer = benzerler(a, mevcut)
        val g = benzer.firstOrNull()?.let { govde(it) }?.ifEmpty { null } ?: govde(a).ifEmpty { a }
        var n = maxOf(2, (benzer.maxOfOrNull { numara(it) ?: 1 } ?: 1) + 1)
        while (var_("$g $n", mevcut)) n++
        return "$g $n"
    }
}

package com.cikti.app.belge

/** Yatay bir sayfa dikey kâğıda döndürülürken sayfanın üst kenarının geleceği yan. */
enum class YatayYon { SOLA, SAGA }

/**
 * Düzlemde afin dönüşüm: x' = a·x + c·y + e, y' = b·x + d·y + f.
 * Sıralama PDF ve Android Matrix ile aynıdır. Koordinatlar sol üstten başlar, y aşağı artar.
 */
data class Donusum(val a: Float, val b: Float, val c: Float, val d: Float, val e: Float, val f: Float) {
    fun uygula(x: Float, y: Float): Pair<Float, Float> = Pair(a * x + c * y + e, b * x + d * y + f)
    fun kaydir(dx: Float, dy: Float): Donusum = copy(e = e + dx, f = f + dy)
}

/**
 * Bir sayfanın kâğıda yerleşimi.
 * [olcek]: kaynak birimden kâğıt pikseline çarpan. [sol], [ust], [genislik], [yukseklik]:
 * içeriğin kâğıtta kapladığı dikdörtgen (piksel).
 */
data class Yerlesim(
    val donusum: Donusum,
    val donduruldu: Boolean,
    val olcek: Float,
    val sol: Float,
    val ust: Float,
    val genislik: Float,
    val yukseklik: Float,
)

object Yerlestirici {
    /**
     * Sayfayı kâğıda en büyük haliyle, ortalayarak ve oranını bozmadan yerleştirir.
     * Sayfanın yönü kâğıdınkinden farklıysa (dikey kâğıtta yatay sayfa) 90° döndürür.
     */
    fun hesapla(
        kaynakGenislik: Float,
        kaynakYukseklik: Float,
        kagitGenislik: Float,
        kagitYukseklik: Float,
        kenar: Float,
        yon: YatayYon,
    ): Yerlesim {
        require(kaynakGenislik > 0f && kaynakYukseklik > 0f) { "Sayfa boyutu geçersiz" }
        val kagitDikey = kagitYukseklik >= kagitGenislik
        val sayfaYatay = kaynakGenislik > kaynakYukseklik
        val cevir = kaynakGenislik != kaynakYukseklik && sayfaYatay == kagitDikey

        val icerikG = if (cevir) kaynakYukseklik else kaynakGenislik
        val icerikY = if (cevir) kaynakGenislik else kaynakYukseklik
        val alanG = (kagitGenislik - 2f * kenar).coerceAtLeast(1f)
        val alanY = (kagitYukseklik - 2f * kenar).coerceAtLeast(1f)
        val s = minOf(alanG / icerikG, alanY / icerikY)
        val yerG = icerikG * s
        val yerY = icerikY * s
        val ox = (kagitGenislik - yerG) / 2f
        val oy = (kagitYukseklik - yerY) / 2f

        val d = when {
            !cevir -> Donusum(s, 0f, 0f, s, ox, oy)
            // Üst kenar sola: (x, y) → (y, G − x)
            yon == YatayYon.SOLA -> Donusum(0f, -s, s, 0f, ox, s * kaynakGenislik + oy)
            // Üst kenar sağa: (x, y) → (Y − y, x)
            else -> Donusum(0f, s, -s, 0f, s * kaynakYukseklik + ox, oy)
        }
        return Yerlesim(d, cevir, s, ox, oy, yerG, yerY)
    }
}

package com.cikti.app.kopru

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.IOException
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream

/**
 * Telefon tarafı protokol: durum sorma ("yokla"), iş gönderme, iptal ve cevap bekleme.
 * Bilgisayardaki Çıktı (bilgisayar/src/Alici.cs) ile aynı kuralları kullanır. Android'e bağlı değildir.
 *
 * İş, başlığı "tur":"is" (A4'e oturtulmuş sayfalar: yazdır) ya da "tarama" (taranmış sayfalar: müşteri/grup
 * klasörüne PDF olarak kaydet ve yazdır) olan bir [Paket]tir (sayfalar JPEG). ntfy'nin ek sınırı (2 MB) yüzünden
 * paketin baytları [PARCA_BOYU]'luk dilimlere bölünür; her dilim ayrı şifreli bir "parca" ekidir.
 * Büyük cevaplar (klasör listesi) ek olarak gelir.
 */
class BilgisayarKanali(private val a: Anahtarlar, private val ntfy: Ntfy = Ntfy()) {

    data class Cevap(
        val durum: String,
        val mesaj: String,
        val sayfa: Int,
        val yazici: String,
        val yaziciVar: Boolean,
        val bilgisayar: String,
        val surum: String,
        /** Tarama: kaydedilen yer ("MÜŞTERİ › GRUP › AD.pdf") ya da kaydetme hatası. */
        val kayit: String = "",
        val kayitHata: String = "",
        val yazdirildi: Boolean = false,
        val yazdirmaHata: String = "",
        /** Klasör listesi: kök klasörün adı ve sıkıştırılmış liste. */
        val kok: String = "",
        val parcalar: List<ByteArray> = emptyList(),
        /** Yazdırma izlenirken (2.0): yazıcının basıldı saydığı sayfa ve toplam (kopyalar dahil). */
        val basilan: Int = 0,
        val toplam: Int = 0,
        /** Yazıcıdaki sorun ("kagit-bitti", "kagit-sikisti", "kapak", "kapali", "hata", "ilerlemiyor") ya da boş. */
        val sorun: String = "",
        /** İş bitti ama arada sorun oldu (eksik sayfa olabilir). */
        val sorunVardi: Boolean = false,
    )

    /** Grup klasörünün içeriği: PDF sayısı ve en son eklenen dosyanın tarihi ("yyyy-MM-dd", bilinmiyorsa boş). */
    data class GrupBilgisi(val pdf: Int, val tarih: String)

    /** Bilgisayardaki kök klasörde bir müşteri klasörü, içindeki grup klasörleri ve (biliniyorsa) grupların içeriği. */
    data class MusteriKlasoru(val ad: String, val gruplar: List<String>, val bilgiler: Map<String, GrupBilgisi> = emptyMap())

    /** Bilgisayara "orada mısın" der; [sureMs] içinde cevap gelmezse null. */
    fun yokla(sureMs: Long = 12_000, devam: () -> Boolean = { true }): Cevap? {
        val no = UUID.randomUUID().toString()
        val t = metinGonder(JSONObject().put("tur", "yokla").put("no", no).put("zaman", System.currentTimeMillis()))
        return cevapBekle(no, baslangic(t), sureMs, devam)
    }

    /**
     * İşi gönderir. [ilerleme] (giden, toplam) bayt ile çağrılır.
     * Cevap beklerken kullanılacak başlangıç zamanını (sunucu saatiyle) döndürür.
     */
    fun isGonder(
        no: String,
        ad: String,
        kopya: Int,
        renkli: Boolean,
        dpi: Int,
        sayfalar: List<ByteArray>,
        izle: Boolean = true,
        ilerleme: ((Long, Long) -> Unit)? = null,
    ): Long {
        val baslik = JSONObject()
            .put("tur", "is")
            .put("no", no)
            .put("ad", ad)
            .put("kopya", kopya)
            .put("renkli", renkli)
            .put("sayfa", sayfalar.size)
            .put("dpi", dpi)
            // Bilgisayar (2.0+) iş yazıcıdan çıkana kadar izleyip ara durumları ("basiliyor", "sorun", "devam") gönderir.
            .put("izle", izle)
            .put("zaman", System.currentTimeMillis())
        return paketGonder(baslik, sayfalar, ilerleme)
    }

    /**
     * Taramayı gönderir: bilgisayar sayfalardan PDF yapıp kök\[musteri]\[grup]\[ad].pdf olarak kaydeder,
     * [yazdir] ise sayfaları A4'e sığdırarak ([yon] "sola"/"saga", [kenarMm]) yazdırır.
     */
    fun taramaGonder(
        no: String,
        musteri: String,
        grup: String,
        ad: String,
        kopya: Int,
        renkli: Boolean,
        yazdir: Boolean,
        yon: String,
        kenarMm: Float,
        sayfalar: List<ByteArray>,
        ilerleme: ((Long, Long) -> Unit)? = null,
    ): Long {
        val baslik = JSONObject()
            .put("tur", "tarama")
            .put("no", no)
            .put("musteri", musteri)
            .put("grup", grup)
            .put("ad", ad)
            .put("kopya", kopya)
            .put("renkli", renkli)
            .put("yazdir", yazdir)
            .put("yon", yon)
            .put("kenar", kenarMm.toDouble())
            .put("sayfa", sayfalar.size)
            .put("zaman", System.currentTimeMillis())
        return paketGonder(baslik, sayfalar, ilerleme)
    }

    /** Bilgisayardaki müşteri ve grup klasörlerini sorar. */
    fun klasorler(sureMs: Long = 15_000, devam: () -> Boolean = { true }): Pair<String, List<MusteriKlasoru>> {
        val no = UUID.randomUUID().toString()
        val t = metinGonder(JSONObject().put("tur", "klasorler").put("no", no).put("zaman", System.currentTimeMillis()))
        val c = cevapBekle(no, baslangic(t), sureMs, devam)
            ?: throw IOException("Bilgisayar cevap vermedi")
        if (c.durum != "klasorler") throw IOException(c.mesaj.ifBlank { "Klasörler alınamadı" })
        val sikisik = c.parcalar.firstOrNull() ?: return c.kok to emptyList()
        val liste = klasorListesiCoz(ac(sikisik))
        // 2. parça (bilgisayar 2.0+): grupların içeriği.
        val ayrinti = c.parcalar.getOrNull(1)?.let { runCatching { klasorBilgileriCoz(ac(it)) }.getOrNull() }
        return c.kok to if (ayrinti == null) liste else bilgileriEkle(liste, ayrinti)
    }

    private fun ac(sikisik: ByteArray): String =
        GZIPInputStream(ByteArrayInputStream(sikisik)).use { it.readBytes() }.toString(Charsets.UTF_8)

    private fun paketGonder(baslik: JSONObject, sayfalar: List<ByteArray>, ilerleme: ((Long, Long) -> Unit)?): Long {
        val no = baslik.getString("no")
        val zarflar = parcala(Paket(baslik, sayfalar).yaz(), no)
        val toplam = zarflar.sumOf { it.size.toLong() }
        var giden = 0L
        var t: Long? = null
        for (z in zarflar) {
            t = ntfy.dosyaGonder(a.konu, z, "is.ck") { g, _ -> ilerleme?.invoke(giden + g, toplam) }
            giden += z.size
        }
        return baslangic(t)
    }

    /** İş paketinin baytlarını şifreli "parca" zarflarına böler. */
    fun parcala(isPaketi: ByteArray, no: String): List<ByteArray> {
        val n = ((isPaketi.size + PARCA_BOYU - 1) / PARCA_BOYU).coerceAtLeast(1)
        require(n <= EN_COK_PARCA) { "iş çok büyük" }
        return List(n) { i ->
            val bas = i * PARCA_BOYU
            val dilim = isPaketi.copyOfRange(bas, minOf(isPaketi.size, bas + PARCA_BOYU))
            val b = JSONObject()
                .put("tur", "parca")
                .put("no", no)
                .put("sira", i)
                .put("toplam", n)
                .put("zaman", System.currentTimeMillis())
            Zarf.kapat(a, Paket(b, listOf(dilim)).yaz())
        }
    }

    fun iptal(no: String) {
        metinGonder(JSONObject().put("tur", "iptal").put("no", no).put("zaman", System.currentTimeMillis()))
    }

    /**
     * İzlenen işin cevaplarını bekler: ara durumlar ("basiliyor", "sorun", "devam") [ara]'ya verilir ve her biri bekleme
     * süresini [izlemeMs] uzatır; son cevabı ("yazdirildi", "yarim", "hata"…) döndürür. İlk cevap [ilkMs] içinde
     * gelmezse ya da ara durumdan sonra süre dolarsa null.
     */
    fun cevaplariBekle(
        no: String,
        since: Long,
        ilkMs: Long,
        izlemeMs: Long,
        devam: () -> Boolean = { true },
        ara: (Cevap) -> Unit,
    ): Cevap? {
        var bitis = System.currentTimeMillis() + ilkMs
        val gorulen = HashSet<String>()
        var son: Cevap? = null
        ntfy.dinle(a.yanitKonusu, since, ilkMs + 4 * izlemeMs, devam = { devam() && System.currentTimeMillis() < bitis }) { m ->
            val id = m.optString("id")
            // Yeniden bağlanınca aynı mesajlar tekrar gelir.
            if (id.isNotEmpty() && !gorulen.add(id)) return@dinle false
            val c = cevapCoz(m, no) ?: return@dinle false
            if (c.durum in ARA_DURUMLAR) {
                bitis = System.currentTimeMillis() + izlemeMs
                ara(c)
                false
            } else {
                son = c
                true
            }
        }
        return son
    }

    /** Cevap konusunu [since]'ten itibaren dinler; [no] numaralı cevabı döndürür, süre dolarsa null. */
    fun cevapBekle(no: String, since: Long, sureMs: Long, devam: () -> Boolean = { true }): Cevap? {
        var bulunan: Cevap? = null
        ntfy.dinle(a.yanitKonusu, since, sureMs, devam) { m ->
            bulunan = cevapCoz(m, no)
            bulunan != null
        }
        return bulunan
    }

    private fun cevapCoz(m: JSONObject, no: String): Cevap? {
        if (m.optString("event") != "message") return null
        val zarf = zarfiAl(m) ?: return null
        val p = runCatching { Paket.oku(Zarf.ac(a, zarf)) }.getOrNull() ?: return null
        val b = p.baslik
        if (b.optString("tur") != "cevap" || b.optString("no") != no) return null
        return Cevap(
            durum = b.optString("durum"),
            mesaj = b.optString("mesaj"),
            sayfa = b.optInt("sayfa"),
            yazici = b.optString("yazici"),
            yaziciVar = b.optBoolean("yaziciVar", true),
            bilgisayar = b.optString("bilgisayar"),
            surum = b.optString("surum"),
            kayit = b.optString("kayit"),
            kayitHata = b.optString("kayitHata"),
            yazdirildi = b.optBoolean("yazdirildi", false),
            yazdirmaHata = b.optString("yazdirmaHata"),
            kok = b.optString("kok"),
            parcalar = p.parcalar,
            basilan = b.optInt("basilan"),
            toplam = b.optInt("toplam"),
            sorun = b.optString("sorun"),
            sorunVardi = b.optBoolean("sorunVardi", false),
        )
    }

    /** Cevap metin (base64) ya da ek olarak gelir; ek ham zarf ya da (ntfy'nin büyük metni eke çevirdiği) base64 olabilir. */
    private fun zarfiAl(m: JSONObject): ByteArray? {
        val ek = m.optJSONObject("attachment")
        if (ek != null) {
            val url = ek.optString("url")
            if (url.isBlank()) return null
            val veri = runCatching { ntfy.indir(url) }.getOrNull() ?: return null
            if (veri.isNotEmpty() && veri[0].toInt() == 1) return veri
            return runCatching { Base64.getDecoder().decode(String(veri, Charsets.US_ASCII).trim()) }.getOrNull()
        }
        return runCatching { Base64.getDecoder().decode(m.optString("message", "").trim()) }.getOrNull()
    }

    private fun metinGonder(baslik: JSONObject): Long? =
        ntfy.metinGonder(a.konu, Base64.getEncoder().encodeToString(Zarf.kapat(a, Paket(baslik).yaz())))

    companion object {
        /** Dilim boyu: şifreleme ve başlık payıyla ntfy'nin 2 MiB ek sınırının altında kalır. */
        const val PARCA_BOYU = 2_000_000
        const val EN_COK_PARCA = 12

        fun yeniNo(): String = UUID.randomUUID().toString()

        /** Son cevaptan önce gelen ara durumlar. */
        val ARA_DURUMLAR = setOf("basiliyor", "sorun", "devam")

        /** Grupların içeriği: her satır "müşteri TAB grup TAB pdf TAB yyyy-MM-dd"; anahtar (katlanmış müşteri, grup adı). */
        fun klasorBilgileriCoz(metin: String): Map<Pair<String, String>, GrupBilgisi> =
            metin.split('\n').mapNotNull { satir ->
                val p = satir.split('\t')
                if (p.size < 3 || p[0].isBlank() || p[1].isBlank()) null
                else (katla(p[0]) to p[1]) to GrupBilgisi(p[2].trim().toIntOrNull() ?: 0, p.getOrElse(3) { "" }.trim())
            }.toMap()

        fun klasorBilgileriMetni(liste: List<MusteriKlasoru>): String =
            liste.flatMap { m -> m.bilgiler.map { (g, b) -> "${m.ad}\t$g\t${b.pdf}\t${b.tarih}" } }.joinToString("\n")

        fun bilgileriEkle(liste: List<MusteriKlasoru>, bilgiler: Map<Pair<String, String>, GrupBilgisi>): List<MusteriKlasoru> =
            liste.map { m ->
                val km = katla(m.ad)
                m.copy(bilgiler = m.gruplar.mapNotNull { g -> bilgiler[km to g]?.let { g to it } }.toMap())
            }

        /** Müşteri adları harf farkı gözetmeden eşlenir (tarama/TaramaSayfasi.katla ile aynı). */
        private fun katla(s: String): String = com.cikti.app.tarama.TaramaSayfasi.katla(s)

        /** Klasör listesi: her satır "müşteri TAB grup TAB grup…". */
        fun klasorListesiCoz(metin: String): List<MusteriKlasoru> =
            metin.split('\n').filter { it.isNotBlank() }.map { satir ->
                val p = satir.split('\t')
                MusteriKlasoru(p[0], p.drop(1).filter { it.isNotBlank() })
            }

        /** "1.10" > "1.9" gibi sürüm karşılaştırması. */
        fun surumKarsilastir(a: String, b: String): Int {
            val x = a.split('.').map { it.toIntOrNull() ?: 0 }
            val y = b.split('.').map { it.toIntOrNull() ?: 0 }
            for (i in 0 until maxOf(x.size, y.size)) {
                val f = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
                if (f != 0) return f
            }
            return 0
        }

        /** Cevap aramaya nereden başlanacağı: sunucunun verdiği zamandan (yoksa telefon saatinden) biraz önce. */
        private fun baslangic(sunucuZamani: Long?): Long =
            if (sunucuZamani != null) sunucuZamani - 5 else System.currentTimeMillis() / 1000 - 120
    }
}

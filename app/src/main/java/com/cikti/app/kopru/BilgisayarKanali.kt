package com.cikti.app.kopru

import org.json.JSONObject
import java.util.Base64
import java.util.UUID

/**
 * Telefon tarafı protokol: durum sorma ("yokla"), iş gönderme, iptal ve cevap bekleme.
 * Bilgisayardaki Çıktı (bilgisayar/src/Alici.cs) ile aynı kuralları kullanır. Android'e bağlı değildir.
 *
 * İş, başlığı "tur":"is" olan bir [Paket]tir (sayfalar JPEG). ntfy'nin ek sınırı (2 MB) yüzünden
 * paketin baytları [PARCA_BOYU]'luk dilimlere bölünür; her dilim ayrı şifreli bir "parca" ekidir.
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
    )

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
            .put("zaman", System.currentTimeMillis())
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
        val zarf = runCatching { Base64.getDecoder().decode(m.optString("message", "").trim()) }.getOrNull() ?: return null
        val b = runCatching { Paket.oku(Zarf.ac(a, zarf)).baslik }.getOrNull() ?: return null
        if (b.optString("tur") != "cevap" || b.optString("no") != no) return null
        return Cevap(
            durum = b.optString("durum"),
            mesaj = b.optString("mesaj"),
            sayfa = b.optInt("sayfa"),
            yazici = b.optString("yazici"),
            yaziciVar = b.optBoolean("yaziciVar", true),
            bilgisayar = b.optString("bilgisayar"),
            surum = b.optString("surum"),
        )
    }

    private fun metinGonder(baslik: JSONObject): Long? =
        ntfy.metinGonder(a.konu, Base64.getEncoder().encodeToString(Zarf.kapat(a, Paket(baslik).yaz())))

    companion object {
        /** Dilim boyu: şifreleme ve başlık payıyla ntfy'nin 2 MiB ek sınırının altında kalır. */
        const val PARCA_BOYU = 2_000_000
        const val EN_COK_PARCA = 12

        fun yeniNo(): String = UUID.randomUUID().toString()

        /** Cevap aramaya nereden başlanacağı: sunucunun verdiği zamandan (yoksa telefon saatinden) biraz önce. */
        private fun baslangic(sunucuZamani: Long?): Long =
            if (sunucuZamani != null) sunucuZamani - 5 else System.currentTimeMillis() / 1000 - 120
    }
}

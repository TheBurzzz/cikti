package com.cikti.app.kopru

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLEncoder

/**
 * ntfy.sh: mesaj/dosya gönderir, konuyu dinler. Android'e bağlı değildir.
 * Ücretsiz kullanımda (IP başına) sınırlar: günde 250 mesaj, ek başına 2 MB, 3 saatte toplam 20 MB ek.
 */
class Ntfy(private val sunucu: String = "https://ntfy.sh", private val ajan: String = "Cikti") {

    /** Gönderir; sunucunun mesaja verdiği zamanı (unix saniye) döndürür. */
    fun metinGonder(konu: String, metin: String): Long? =
        gonder(konu, "POST", metin.toByteArray(Charsets.UTF_8), null, null)

    /** İkili veriyi ek olarak gönderir; [ilerleme] (giden, toplam) bayt ile çağrılır. */
    fun dosyaGonder(konu: String, veri: ByteArray, dosyaAdi: String, ilerleme: ((Long, Long) -> Unit)? = null): Long? =
        gonder(konu, "PUT", veri, dosyaAdi, ilerleme)

    private fun gonder(konu: String, yontem: String, veri: ByteArray, dosyaAdi: String?, ilerleme: ((Long, Long) -> Unit)?): Long? {
        val c = (URL("$sunucu/$konu").openConnection() as HttpURLConnection).apply {
            requestMethod = yontem
            doOutput = true
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", ajan)
            if (dosyaAdi != null) {
                setRequestProperty("Filename", dosyaAdi)
                setRequestProperty("Content-Type", "application/octet-stream")
            } else {
                setRequestProperty("Content-Type", "text/plain; charset=utf-8")
            }
            setFixedLengthStreamingMode(veri.size.toLong())
        }
        try {
            c.outputStream.use { o ->
                var i = 0
                while (i < veri.size) {
                    val n = minOf(32 * 1024, veri.size - i)
                    o.write(veri, i, n)
                    i += n
                    ilerleme?.invoke(i.toLong(), veri.size.toLong())
                }
            }
            val kod = c.responseCode
            if (kod !in 200..299) {
                val ayrinti = runCatching { c.errorStream?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
                throw NtfyHatasi(kod, ayrinti.orEmpty())
            }
            val yanit = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
            return runCatching { JSONObject(yanit).optLong("time").takeIf { it > 0 } }.getOrNull()
        } finally {
            c.disconnect()
        }
    }

    /**
     * Konuyu [since]'ten (unix saniye) itibaren akış olarak dinler. [satir] true dönerse ya da süre
     * dolarsa biter. Bağlantı kesilirse süre bitene kadar yeniden bağlanır. Bulunduysa true döner.
     */
    fun dinle(konu: String, since: Long, sureMs: Long, devam: () -> Boolean = { true }, satir: (JSONObject) -> Boolean): Boolean {
        val bitis = System.currentTimeMillis() + sureMs
        while (devam()) {
            val kalan = bitis - System.currentTimeMillis()
            if (kalan <= 0) return false
            val c = (URL("$sunucu/$konu/json?since=$since").openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                // Bekleme sırasında iptal edilebilsin diye kısa aralıklarla yeniden bağlanır.
                readTimeout = kalan.coerceIn(1_000, 15_000).toInt()
                setRequestProperty("User-Agent", ajan)
            }
            try {
                if (c.responseCode !in 200..299) throw NtfyHatasi(c.responseCode, "")
                c.inputStream.bufferedReader(Charsets.UTF_8).use { r ->
                    while (devam() && System.currentTimeMillis() < bitis) {
                        val s = r.readLine() ?: break
                        if (s.isBlank()) continue
                        val j = runCatching { JSONObject(s) }.getOrNull() ?: continue
                        if (satir(j)) return true
                    }
                }
            } catch (_: SocketTimeoutException) {
                // Süre içinde yeni satır gelmedi: yeniden bağlan.
            } catch (e: IOException) {
                if (System.currentTimeMillis() + 2_000 >= bitis) return false
                Thread.sleep(2_000)
            } finally {
                c.disconnect()
            }
        }
        return false
    }

    /** Bir mesajın ekini indirir. */
    fun indir(url: String): ByteArray {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 60_000
            setRequestProperty("User-Agent", ajan)
        }
        try {
            if (c.responseCode !in 200..299) throw NtfyHatasi(c.responseCode, "")
            return c.inputStream.use { it.readBytes() }
        } finally {
            c.disconnect()
        }
    }

    /** Konudaki mesajları bekletmeden çeker. */
    fun yokla(konu: String, since: String): List<JSONObject> {
        val adres = "$sunucu/$konu/json?poll=1&since=" + URLEncoder.encode(since, "UTF-8")
        val c = (URL(adres).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            setRequestProperty("User-Agent", ajan)
        }
        try {
            if (c.responseCode !in 200..299) throw NtfyHatasi(c.responseCode, "")
            return c.inputStream.bufferedReader(Charsets.UTF_8).useLines { satirlar ->
                satirlar.filter { it.isNotBlank() }
                    .mapNotNull { runCatching { JSONObject(it) }.getOrNull() }
                    .toList()
            }
        } finally {
            c.disconnect()
        }
    }
}

/** ntfy'nin HTTP hatası; 413/429 ücretsiz kullanım sınırı demektir. */
class NtfyHatasi(val kod: Int, val ayrinti: String) : IOException("ntfy HTTP $kod ${ayrinti.take(120)}") {
    val sinir: Boolean get() = kod == 413 || kod == 429
}

package com.cikti.app.yazici

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Yazıcıyla yerel ağda IPP (http, 631) üzerinden konuşur. Android'e bağlı değildir. */
class IppIstemci(val host: String, val port: Int = 631, yol: String = "ipp/print") {
    val yol: String = yol.trim('/').ifEmpty { "ipp/print" }
    private val hostUri = if (host.contains(':') && !host.startsWith("[")) "[${host.replace("%", "%25")}]" else host
    val yaziciUri = "ipp://$hostUri:$port/${this.yol}"
    private val httpAdresi = URL("http://$hostUri:$port/${this.yol}")
    private var istekNo = 1

    fun yeniIstek(islem: Int): IppIstek =
        IppIstek.standart(islem, istekNo++, yaziciUri).isim("requesting-user-name", "Cikti")

    fun ozellikleriAl(): IppYanit {
        val istek = yeniIstek(IppIslem.GET_PRINTER_ATTRIBUTES)
            .anahtar("requested-attributes", *ISTENENLER)
            .bitir()
        return gonder(istek, null, null, 8_000)
    }

    /**
     * İsteği (ve varsa belgeyi) tek POST ile gönderir, cevabı çözer.
     * [ilerleme] (giden, toplam) bayt ile çağrılır.
     */
    fun gonder(istek: ByteArray, belge: File?, ilerleme: ((Long, Long) -> Unit)?, okumaSuresiMs: Int): IppYanit {
        val baglanti = (httpAdresi.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            doInput = true
            useCaches = false
            connectTimeout = 5_000
            readTimeout = okumaSuresiMs
            setRequestProperty("Content-Type", "application/ipp")
            setRequestProperty("Accept", "application/ipp")
        }
        val toplam = istek.size.toLong() + (belge?.length() ?: 0L)
        baglanti.setFixedLengthStreamingMode(toplam)
        try {
            baglanti.outputStream.use { o ->
                o.write(istek)
                var giden = istek.size.toLong()
                belge?.inputStream()?.use { g ->
                    val tampon = ByteArray(64 * 1024)
                    while (true) {
                        val n = g.read(tampon)
                        if (n < 0) break
                        o.write(tampon, 0, n)
                        giden += n
                        ilerleme?.invoke(giden, toplam)
                    }
                }
                o.flush()
            }
            val kod = baglanti.responseCode
            if (kod != HttpURLConnection.HTTP_OK) throw IOException("yazıcı HTTP $kod döndürdü")
            return IppCozucu.coz(baglanti.inputStream.use { it.readBytes() })
        } finally {
            baglanti.disconnect()
        }
    }

    companion object {
        val ISTENENLER = arrayOf(
            "printer-make-and-model", "printer-name", "printer-uuid",
            "printer-state", "printer-state-reasons",
            "document-format-supported",
            "pwg-raster-document-resolution-supported", "pwg-raster-document-type-supported",
            "print-color-mode-supported", "compression-supported",
            "media-supported", "media-default", "print-quality-supported",
            "print-scaling-supported", "copies-supported", "urf-supported",
        )
    }
}

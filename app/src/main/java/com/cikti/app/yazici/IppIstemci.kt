package com.cikti.app.yazici

import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.HttpURLConnection
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.URL
import java.net.URLConnection
import java.net.UnknownHostException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.X509TrustManager

/**
 * Yazıcıyla yerel ağda IPP (631) üzerinden konuşur. Android'e bağlı değildir.
 * [acici]: bağlantıyı açan fonksiyon (Android'de yazıcının Wi-Fi ağına bağlı açılır).
 * Yazıcı düz IPP'yi kabul etmezse şifreli IPPS'e geçer.
 */
class IppIstemci(
    val host: String,
    val port: Int = 631,
    yol: String = "ipp/print",
    private val acici: (URL) -> URLConnection = { it.openConnection() },
    guvenli: Boolean = false,
) {
    val yol: String = yol.trim('/').ifEmpty { "ipp/print" }
    private val hostUri = if (host.contains(':') && !host.startsWith("[")) "[${host.replace("%", "%25")}]" else host
    private val httpAdresi = URL("http://$hostUri:$port/${this.yol}")
    private val httpsAdresi = URL("https://$hostUri:$port/${this.yol}")
    private var istekNo = 1

    @Volatile
    var guvenli: Boolean = guvenli
        private set

    val yaziciUri: String get() = (if (guvenli) "ipps" else "ipp") + "://$hostUri:$port/$yol"

    fun yeniIstek(islem: Int): IppIstek =
        IppIstek.standart(islem, istekNo++, yaziciUri).isim("requesting-user-name", "Cikti")

    /** Yazıcının özelliklerini sorar. Düz IPP olmazsa (ve sorun zaman aşımı değilse) IPPS'i dener. */
    fun ozellikleriAl(): IppYanit {
        try {
            return gonder(ozellikIstegi(), null, null, 15_000)
        } catch (e: Exception) {
            if (guvenli || e is SocketTimeoutException || e is NoRouteToHostException || e is UnknownHostException) throw e
            guvenli = true
            try {
                return gonder(ozellikIstegi(), null, null, 15_000)
            } catch (e2: Exception) {
                guvenli = false
                throw e
            }
        }
    }

    private fun ozellikIstegi() = yeniIstek(IppIslem.GET_PRINTER_ATTRIBUTES)
        .anahtar("requested-attributes", *ISTENENLER)
        .bitir()

    /**
     * İsteği (ve varsa belgeyi) tek POST ile gönderir, cevabı çözer.
     * [ilerleme] (giden, toplam) bayt ile çağrılır.
     */
    fun gonder(istek: ByteArray, belge: File?, ilerleme: ((Long, Long) -> Unit)?, okumaSuresiMs: Int): IppYanit {
        val baglanti = (acici(if (guvenli) httpsAdresi else httpAdresi) as HttpURLConnection).apply {
            if (this is HttpsURLConnection) {
                // Yazıcılar kendi imzaladıkları sertifikayı kullanır; yalnızca bu yerel bağlantı için kabul edilir.
                sslSocketFactory = HER_SERTIFIKA.socketFactory
                setHostnameVerifier { _, _ -> true }
            }
            requestMethod = "POST"
            doOutput = true
            doInput = true
            useCaches = false
            connectTimeout = 8_000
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

        private val HER_SERTIFIKA: SSLContext by lazy {
            SSLContext.getInstance("TLS").apply {
                init(null, arrayOf(object : X509TrustManager {
                    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
                    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
                }), SecureRandom())
            }
        }

        /** Bağlantı hatasının kısa Türkçe açıklaması (ham ayrıntıyla). */
        fun hataAciklamasi(e: Throwable): String {
            val ozet = when (e) {
                is SocketTimeoutException -> "zaman aşımı"
                is NoRouteToHostException -> "yazıcıya yol yok"
                is ConnectException -> "bağlantı kurulamadı"
                is UnknownHostException -> "adres bulunamadı"
                is SSLException -> "şifreli bağlantı kurulamadı"
                is IppHatasi -> return e.message ?: "yazıcının cevabı anlaşılamadı"
                else -> null
            }
            val ham = e.message?.trim()?.take(140)?.takeIf { it.isNotEmpty() }
            return when {
                ozet != null && ham != null -> "$ozet: $ham"
                ozet != null -> ozet
                ham != null -> ham
                else -> e.javaClass.simpleName
            }
        }
    }
}

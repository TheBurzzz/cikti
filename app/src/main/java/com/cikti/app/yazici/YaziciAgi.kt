package com.cikti.app.yazici

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.URL
import java.net.URLConnection

/**
 * Telefon Wi-Fi zayıf diye interneti mobil veriden kullanırken bile yazıcıyla
 * Wi-Fi üzerinden konuşabilmek için yazıcının bulunduğu yerel ağı seçer.
 */
object YaziciAgi {

    /** Yazıcıyla aynı alt ağdaki Wi-Fi/Ethernet ağı; yoksa herhangi bir Wi-Fi/Ethernet ağı; o da yoksa null. */
    fun bul(context: Context, host: String): Network? {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
        val hedef = AltAg.ipv4(host)
        var yedek: Network? = null
        @Suppress("DEPRECATION")
        for (ag in cm.allNetworks) {
            val ozellik = cm.getNetworkCapabilities(ag) ?: continue
            val yerel = ozellik.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                ozellik.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            if (!yerel) continue
            val baglanti = cm.getLinkProperties(ag)
            if (hedef != null && baglanti != null && baglanti.linkAddresses.any { la ->
                    val a = la.address
                    a is Inet4Address && AltAg.ayni(a.address, la.prefixLength, hedef)
                }
            ) return ag
            if (yedek == null) yedek = ag
        }
        return yedek
    }

    fun yerelAgVar(context: Context): Boolean = bul(context, "") != null

    /** Telefon, yazıcıyla aynı alt ağdaki bir Wi-Fi/Ethernet ağına bağlı mı? */
    fun ayniAgda(context: Context, host: String): Boolean {
        val hedef = AltAg.ipv4(host) ?: return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        return cm.allNetworks.any { ag ->
            val ozellik = cm.getNetworkCapabilities(ag)
            val yerel = ozellik != null && (ozellik.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                ozellik.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
            yerel && cm.getLinkProperties(ag)?.linkAddresses?.any { la ->
                val a = la.address
                a is Inet4Address && AltAg.ayni(a.address, la.prefixLength, hedef)
            } == true
        }
    }

    /** Bağlantıyı verilen ağa bağlı açan fonksiyon (ağ null ise varsayılan ağ). */
    fun acici(ag: Network?): (URL) -> URLConnection = { url -> ag?.openConnection(url) ?: url.openConnection() }
}

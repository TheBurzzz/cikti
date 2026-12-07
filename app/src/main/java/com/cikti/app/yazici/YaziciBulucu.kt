package com.cikti.app.yazici

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.cikti.app.KayitliYazici
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Inet4Address
import java.util.Collections
import kotlin.coroutines.resume

data class BulunanYazici(
    val ad: String,
    val host: String,
    val port: Int,
    val yol: String,
    val model: String?,
    val uuid: String?,
) {
    val anahtar: String get() = uuid ?: ad
    fun kayit() = KayitliYazici(ad, host, port, yol, model, uuid)
    fun ayni(k: KayitliYazici): Boolean =
        (uuid != null && k.uuid != null && uuid.equals(k.uuid, ignoreCase = true)) || ad == k.ad
}

/** Aynı ağdaki IPP yazıcılarını (Bonjour / mDNS, _ipp._tcp) bulur. */
class YaziciBulucu(context: Context) {
    private val nsd = context.getSystemService(NsdManager::class.java)

    suspend fun ara(sureMs: Long, bulundu: (BulunanYazici) -> Unit = {}): List<BulunanYazici> = coroutineScope {
        val sonuc = Collections.synchronizedMap(LinkedHashMap<String, BulunanYazici>())
        val kuyruk = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val dinleyici = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                kuyruk.trySend(serviceInfo)
            }
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        }
        val basladi = runCatching { nsd.discoverServices("_ipp._tcp", NsdManager.PROTOCOL_DNS_SD, dinleyici) }.isSuccess
        if (!basladi) return@coroutineScope emptyList()
        val cozucu = launch {
            for (bilgi in kuyruk) {
                val y = coz(bilgi) ?: continue
                if (sonuc.put(y.anahtar, y) == null) withContext(Dispatchers.Main) { bulundu(y) }
            }
        }
        delay(sureMs)
        runCatching { nsd.stopServiceDiscovery(dinleyici) }
        kuyruk.close()
        withTimeoutOrNull(4_000) { cozucu.join() }
        cozucu.cancel()
        synchronized(sonuc) { sonuc.values.toList() }
    }

    @Suppress("DEPRECATION")
    private suspend fun coz(bilgi: NsdServiceInfo): BulunanYazici? = withTimeoutOrNull(4_000) {
        suspendCancellableCoroutine { devam ->
            val d = object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    if (devam.isActive) devam.resume(null)
                }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    if (devam.isActive) devam.resume(donustur(serviceInfo))
                }
            }
            runCatching { nsd.resolveService(bilgi, d) }.onFailure { if (devam.isActive) devam.resume(null) }
        }
    }

    @Suppress("DEPRECATION")
    private fun donustur(s: NsdServiceInfo): BulunanYazici? {
        val adres = if (Build.VERSION.SDK_INT >= 34) {
            s.hostAddresses.firstOrNull { it is Inet4Address } ?: s.hostAddresses.firstOrNull()
        } else {
            s.host
        } ?: return null
        val host = adres.hostAddress ?: return null
        fun txt(k: String): String? = s.attributes.entries
            .firstOrNull { it.key.equals(k, ignoreCase = true) }?.value
            ?.let { String(it, Charsets.UTF_8) }?.takeIf { it.isNotBlank() }
        return BulunanYazici(
            ad = s.serviceName,
            host = host,
            port = if (s.port > 0) s.port else 631,
            yol = txt("rp") ?: "ipp/print",
            model = txt("ty"),
            uuid = txt("UUID"),
        )
    }
}

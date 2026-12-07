package com.cikti.app.yazici

/** IPv4 alt ağ hesapları (Android'e bağlı değil). */
object AltAg {
    /** "192.168.2.3" gibi bir adresi 4 bayta çevirir; IPv4 değilse null. DNS sorgusu yapmaz. */
    fun ipv4(metin: String): ByteArray? {
        val parcalar = metin.trim().split('.')
        if (parcalar.size != 4) return null
        val sonuc = ByteArray(4)
        for (i in 0 until 4) {
            val s = parcalar[i].toIntOrNull() ?: return null
            if (s !in 0..255) return null
            sonuc[i] = s.toByte()
        }
        return sonuc
    }

    /** [adres]/[onEk] ağı [hedef]'i içeriyor mu? */
    fun ayni(adres: ByteArray, onEk: Int, hedef: ByteArray): Boolean {
        if (adres.size != 4 || hedef.size != 4) return false
        val p = onEk.coerceIn(0, 32)
        val maske = if (p == 0) 0 else -1 shl (32 - p)
        return (sayi(adres) and maske) == (sayi(hedef) and maske)
    }

    private fun sayi(a: ByteArray): Int =
        ((a[0].toInt() and 0xFF) shl 24) or ((a[1].toInt() and 0xFF) shl 16) or
            ((a[2].toInt() and 0xFF) shl 8) or (a[3].toInt() and 0xFF)
}

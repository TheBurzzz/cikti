package com.cikti.app

import android.content.Context
import com.cikti.app.belge.YatayYon
import com.cikti.app.kopru.Anahtarlar

data class KayitliYazici(
    val ad: String,
    val host: String,
    val port: Int,
    val yol: String,
    val model: String?,
    val uuid: String?,
) {
    val gorunenAd: String get() = model?.takeIf { it.isNotBlank() } ?: ad
}

class Ayarlar(context: Context) {
    private val p = context.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)

    var yazici: KayitliYazici?
        get() {
            val host = p.getString("y_host", null) ?: return null
            return KayitliYazici(
                ad = p.getString("y_ad", null) ?: host,
                host = host,
                port = p.getInt("y_port", 631),
                yol = p.getString("y_yol", null) ?: "ipp/print",
                model = p.getString("y_model", null),
                uuid = p.getString("y_uuid", null),
            )
        }
        set(v) {
            val e = p.edit()
            if (v == null) {
                listOf("y_ad", "y_host", "y_port", "y_yol", "y_model", "y_uuid").forEach { e.remove(it) }
            } else {
                e.putString("y_ad", v.ad).putString("y_host", v.host).putInt("y_port", v.port)
                    .putString("y_yol", v.yol).putString("y_model", v.model).putString("y_uuid", v.uuid)
            }
            e.apply()
        }

    var renkli: Boolean
        get() = p.getBoolean("renkli", false)
        set(v) = p.edit().putBoolean("renkli", v).apply()

    var yatayYon: YatayYon
        get() = if (p.getString("yon", "sol") == "sag") YatayYon.SAGA else YatayYon.SOLA
        set(v) = p.edit().putString("yon", if (v == YatayYon.SAGA) "sag" else "sol").apply()

    /** İş bilgisayarındaki Çıktı ile eşleşme anahtarı (QR'dan). */
    var bilgisayar: Anahtarlar?
        get() = Anahtarlar.qrdanOku(p.getString("pc_qr", null))
        set(v) {
            val e = p.edit()
            if (v == null) e.remove("pc_qr").remove("pc_ad") else e.putString("pc_qr", v.qrMetni())
            e.apply()
        }

    var bilgisayarAdi: String?
        get() = p.getString("pc_ad", null)
        set(v) = p.edit().putString("pc_ad", v).apply()

    /** Taramada son seçilen müşteri (bir sonraki taramada seçili gelsin). */
    var sonMusteri: String
        get() = p.getString("t_musteri", "") ?: ""
        set(v) = p.edit().putString("t_musteri", v).apply()

    /** Bilgisayardan son alınan klasör listesi ("müşteri TAB grup…" satırları) ve kök klasörün adı. */
    var klasorListesi: String
        get() = p.getString("t_klasorler", "") ?: ""
        set(v) = p.edit().putString("t_klasorler", v).apply()
    var klasorKoku: String
        get() = p.getString("t_kok", "") ?: ""
        set(v) = p.edit().putString("t_kok", v).apply()

    /** Grup klasörlerinin içeriği (PDF sayısı, son tarih): satır başına "müşteri TAB grup TAB pdf TAB tarih". */
    var klasorBilgileri: String
        get() = p.getString("t_klasor_bilgi", "") ?: ""
        set(v) = p.edit().putString("t_klasor_bilgi", v).apply()

    /** Kâğıt kenarında bırakılan boşluk (mm). */
    var kenarMm: Float
        get() = p.getFloat("kenar", 5f)
        set(v) = p.edit().putFloat("kenar", v).apply()
}

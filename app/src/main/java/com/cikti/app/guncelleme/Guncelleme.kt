package com.cikti.app.guncelleme

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.content.pm.SigningInfo
import android.os.Build
import com.cikti.app.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class GuncellemeBilgisi(
    val surum: String,
    val kod: Int,
    val apk: String,
    val boyut: Long,
    val sha256: String,
    val notlar: List<String>,
)

/** GitHub'daki guncelleme.json'a bakar; yeni sürümü indirir, doğrular ve kurar. */
object Guncelleme {
    private const val DEPO = "https://raw.githubusercontent.com/TheBurzzz/cikti/main/"
    const val SAYFA = "https://github.com/TheBurzzz/cikti"

    suspend fun denetle(): GuncellemeBilgisi? = withContext(Dispatchers.IO) {
        val j = JSONObject(metinGetir(DEPO + "guncelleme.json?t=" + System.currentTimeMillis()))
        val notlar = j.optJSONArray("notlar")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
        val b = GuncellemeBilgisi(
            surum = j.getString("surum"),
            kod = j.getInt("kod"),
            apk = j.getString("apk"),
            boyut = j.optLong("boyut", -1L),
            sha256 = j.optString("sha256", ""),
            notlar = notlar,
        )
        if (b.kod > BuildConfig.VERSION_CODE) b else null
    }

    suspend fun indir(context: Context, b: GuncellemeBilgisi, ilerleme: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val hedef = File(context.cacheDir, "guncelleme/Cikti.apk").apply { parentFile?.mkdirs(); delete() }
        val c = URL(DEPO + b.apk).openConnection() as HttpURLConnection
        c.connectTimeout = 10_000
        c.readTimeout = 30_000
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
            val toplam = if (b.boyut > 0) b.boyut else c.contentLengthLong
            val ozet = MessageDigest.getInstance("SHA-256")
            c.inputStream.use { g ->
                hedef.outputStream().use { o ->
                    val t = ByteArray(64 * 1024)
                    var gelen = 0L
                    var son = -1
                    while (true) {
                        val n = g.read(t)
                        if (n < 0) break
                        o.write(t, 0, n)
                        ozet.update(t, 0, n)
                        gelen += n
                        if (toplam > 0) {
                            val y = (gelen * 100 / toplam).toInt().coerceAtMost(100)
                            if (y != son) {
                                son = y
                                ilerleme(y)
                            }
                        }
                    }
                }
            }
            val hex = ozet.digest().joinToString("") { "%02x".format(it) }
            if (b.sha256.isNotEmpty() && !hex.equals(b.sha256, ignoreCase = true)) {
                hedef.delete()
                throw IOException("indirilen dosya doğrulanamadı")
            }
            hedef
        } finally {
            c.disconnect()
        }
    }

    /** İndirilen APK aynı anahtarla mı imzalanmış? Değilse Android kurulumu zaten reddeder. */
    fun imzaUyumlu(context: Context, apk: File): Boolean {
        val pm = context.packageManager
        val yeni = runCatching {
            pm.getPackageArchiveInfo(apk.path, PackageManager.GET_SIGNING_CERTIFICATES)?.signingInfo
        }.getOrNull() ?: return true
        val eski = runCatching {
            pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES).signingInfo
        }.getOrNull() ?: return true
        return imzalar(yeni).intersect(imzalar(eski)).isNotEmpty()
    }

    private fun imzalar(s: SigningInfo): Set<String> {
        val liste = if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory
        return liste.orEmpty().map { it.toCharsString() }.toSet()
    }

    fun kur(context: Context, apk: File) {
        val yukleyici = context.packageManager.packageInstaller
        val p = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        p.setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= 31) {
            p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = yukleyici.createSession(p)
        yukleyici.openSession(id).use { s ->
            apk.inputStream().use { g ->
                s.openWrite("Cikti.apk", 0, apk.length()).use { o ->
                    g.copyTo(o)
                    s.fsync(o)
                }
            }
            val niyet = Intent(context, KurulumAlici::class.java).setAction(KurulumAlici.EYLEM)
            val bekleyen = PendingIntent.getBroadcast(
                context, id, niyet,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            s.commit(bekleyen.intentSender)
        }
    }

    private fun metinGetir(adres: String): String {
        val c = URL(adres).openConnection() as HttpURLConnection
        c.connectTimeout = 8_000
        c.readTimeout = 15_000
        c.setRequestProperty("Cache-Control", "no-cache")
        try {
            if (c.responseCode != HttpURLConnection.HTTP_OK) throw IOException("HTTP ${c.responseCode}")
            return c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            c.disconnect()
        }
    }
}

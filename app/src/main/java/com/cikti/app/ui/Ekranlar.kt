@file:OptIn(ExperimentalMaterial3Api::class)

package com.cikti.app.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cikti.app.AnaModel
import com.cikti.app.BilgisayarDurumu
import com.cikti.app.BuildConfig
import com.cikti.app.Ekran
import com.cikti.app.R
import com.cikti.app.SayfaDurumu
import com.cikti.app.YazdirmaDurumu
import com.cikti.app.belge.YatayYon
import com.cikti.app.tarama.Tarayici
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import kotlinx.coroutines.delay
import java.util.Locale
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.BoxWithConstraints

@Composable
fun Uygulama(model: AnaModel, activity: ComponentActivity) {
    val geri: () -> Unit = {
        if (model.ekran == Ekran.Onizleme && model.paylasimdan) activity.finish() else model.geri()
    }
    BackHandler(enabled = model.ekran != Ekran.Ana, onBack = geri)
    when (model.ekran) {
        Ekran.Ana -> AnaEkran(model, activity)
        Ekran.Onizleme -> OnizlemeEkrani(model, activity, geri)
        Ekran.Yazici -> YaziciEkrani(model, activity, geri)
        Ekran.Ayarlar -> AyarlarEkrani(model, activity, geri)
        Ekran.Tarama -> TaramaEkrani(model, activity, geri)
        Ekran.TaraYazdir -> TaraYazdirEkrani(model, activity)
    }
}

// ---------------------------------------------------------------- Ana ekran

@Composable
private fun AnaEkran(model: AnaModel, activity: ComponentActivity) {
    val renkler = MaterialTheme.colorScheme
    val secici = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uriler ->
        if (uriler.isNotEmpty()) model.belgeAc(uriler, paylasim = false)
    }
    val tarayici = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        model.taraYazdirBasla(if (r.resultCode == Activity.RESULT_OK) GmsDocumentScanningResult.fromActivityResultIntent(r.data) else null)
    }
    LaunchedEffect(Unit) { model.durumlariKontrolEt() }
    Scaffold(
        containerColor = renkler.background,
        topBar = {
            TopAppBar(
                title = { Text("Çıktı", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = { model.git(Ekran.Ayarlar) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ayarlar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = renkler.background),
            )
        },
    ) { ic ->
        Column(
            Modifier.fillMaxSize().padding(ic).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            GuncellemeSeridi(model, activity)
            BekleyenTaramalar(model)
            YolKarti(model) {
                model.git(Ekran.Yazici)
            }
            TaraKarti(model, activity)
            IkincilKart(R.drawable.ic_tara, "Tara ve yazdır", "Kaydetmeden, sadece çıktı") {
                if (model.yazici == null && !model.bilgisayarEslesti) {
                    Toast.makeText(activity, "Önce yazıcıyı ya da bilgisayarı seç", Toast.LENGTH_LONG).show()
                    model.git(Ekran.Yazici)
                } else {
                    Tarayici.ac(activity) { tarayici.launch(it) }
                }
            }
            IkincilKart(R.drawable.ic_yazici, "PDF seç ve yazdır", "PDF ya da resim") {
                secici.launch(arrayOf("application/pdf", "image/*"))
            }
            Text(
                "Ya da başka bir uygulamada: Paylaş → Çıktı",
                style = MaterialTheme.typography.bodySmall,
                color = renkler.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Ana ekrandaki küçük eylem kartı. */
@Composable
private fun IkincilKart(ikon: Int, baslik: String, alt: String, tikla: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    Card(
        onClick = tikla,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = renkler.primaryContainer, contentColor = renkler.onPrimaryContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(renkler.onPrimaryContainer.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(ikon), contentDescription = null, modifier = Modifier.size(26.dp))
            }
            Spacer(Modifier.width(16.dp))
            Column {
                Text(baslik, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(alt, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

// ---------------------------------------------------------------- Önizleme

@Composable
private fun OnizlemeEkrani(model: AnaModel, activity: ComponentActivity, geri: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    Scaffold(
        containerColor = renkler.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = geri) { Icon(Icons.Filled.Close, contentDescription = "Kapat") }
                },
                title = {
                    Column {
                        Text(
                            model.belgeAdi.ifBlank { "Açılıyor…" },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (model.sayfalar.isNotEmpty()) {
                            Text("${model.sayfalar.size} sayfa", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { model.git(Ekran.Ayarlar) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ayarlar")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = renkler.background),
            )
        },
        bottomBar = {
            if (!model.yukleniyor && model.belgeHatasi == null && model.sayfalar.isNotEmpty()) {
                YazdirmaPaneli(model, model.kopya, { model.kopya = it }, model.renkli, { model.renkli = it }, model.seciliSayisi) {
                    model.yazdir()
                }
            }
        },
    ) { ic ->
        Column(Modifier.fillMaxSize().padding(ic)) {
            GuncellemeSeridi(model, activity, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            when {
                model.yukleniyor -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                model.belgeHatasi != null -> Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = renkler.error, modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(12.dp))
                    Text(model.belgeHatasi ?: "", textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyLarge)
                    Spacer(Modifier.height(20.dp))
                    OutlinedButton(onClick = geri) { Text("Kapat") }
                }
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 150.dp),
                    contentPadding = PaddingValues(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(model.sayfalar) { i, s ->
                        SayfaKarti(i, s) { model.sayfaDegistir(i) }
                    }
                }
            }
        }
    }
    YazdirmaPenceresi(model, activity)
}

@Composable
private fun SayfaKarti(no: Int, s: SayfaDurumu, tikla: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    val sekil = RoundedCornerShape(12.dp)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(210f / 297f)
                .clip(sekil)
                .background(Color.White)
                .border(if (s.secili) 2.5.dp else 1.dp, if (s.secili) renkler.primary else renkler.outlineVariant, sekil)
                .clickable(onClick = tikla),
        ) {
            val resim = s.onizleme
            if (resim != null) {
                Image(resim, contentDescription = "Sayfa ${no + 1}", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(26.dp), strokeWidth = 2.dp)
            }
            if (!s.secili) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.65f)))
            SecimIsareti(s.secili, Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (s.sayfa.yatay) "Sayfa ${no + 1} · döndürüldü" else "Sayfa ${no + 1}",
            style = MaterialTheme.typography.labelMedium,
            color = if (s.secili) renkler.onSurface else renkler.onSurfaceVariant,
        )
    }
}

/** Yazdırma ekranlarının altı: nereden yazdırılacağı, kopya, renk ve Yazdır düğmesi. */
@Composable
fun YazdirmaPaneli(
    model: AnaModel,
    kopya: Int,
    kopyaDegisti: (Int) -> Unit,
    renkli: Boolean,
    renkliDegisti: (Boolean) -> Unit,
    sayfa: Int,
    yazdir: () -> Unit,
) {
    val renkler = MaterialTheme.colorScheme
    Surface(
        color = renkler.surfaceContainer,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { model.git(Ekran.Yazici) }.padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pc = model.bilgisayarEslesti
                Icon(
                    painterResource(if (pc) R.drawable.ic_bilgisayar else R.drawable.ic_yazici),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = renkler.onSurfaceVariant,
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    when {
                        pc -> (model.bilgisayarAdi ?: "İş bilgisayarı") + " üzerinden"
                        else -> model.yazici?.gorunenAd ?: "Yazıcı seçilmedi — dokun"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = renkler.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (pc) {
                    Spacer(Modifier.width(8.dp))
                    BilgisayarDurumYazisi(model.bilgisayarDurumu)
                } else if (model.yazici != null) {
                    Spacer(Modifier.width(8.dp))
                    YaziciDurumYazisi(model.yaziciDurumu)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KopyaSecici(kopya) { kopyaDegisti(it.coerceIn(1, 20)) }
                Spacer(Modifier.width(8.dp))
                // Kalan genişliğin hepsi: "Siyah-beyaz" kesilmeden sığsın.
                Secenekler(listOf("Siyah-beyaz", "Renkli"), if (renkli) 1 else 0, Modifier.weight(1f), isaret = false) {
                    renkliDegisti(it == 1)
                }
            }
            val n = sayfa
            Button(
                onClick = yazdir,
                enabled = n > 0,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(painterResource(R.drawable.ic_yazici), contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        n == 0 -> "Yazdırılacak sayfa seç"
                        kopya > 1 -> "Yazdır · $n sayfa × $kopya"
                        else -> "Yazdır · $n sayfa"
                    },
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

/**
 * Yazdırma sürerken ve bitince çıkan pencere. [tamam]: başarıdan sonra "Tamam"; [tekrar]: hatadan sonra "Tekrar dene".
 */
@Composable
fun YazdirmaPenceresi(
    model: AnaModel,
    activity: ComponentActivity,
    tamam: () -> Unit = { if (model.paylasimdan) activity.finish() else model.yazdirmaDurumunuKapat() },
    tekrar: () -> Unit = { model.yazdir() },
) {
    val d = model.yazdirma
    // Sorun görünmese de kâğıt eksik çıktıysa sayfaları seçip yeniden yazdırmak için.
    var eksik by remember(d) { mutableStateOf(false) }
    LaunchedEffect(d, eksik) {
        // Paylaşımdan gelindiyse sorunsuz bitince OneDrive'a (ya da geldiği yere) dönülür; sorun olduysa beklenir.
        if (d is YazdirmaDurumu.Basarili && d.sorun.isEmpty() && !eksik && model.paylasimdan) {
            delay(1_800)
            activity.finish()
        }
    }
    if (d is YazdirmaDurumu.Bos) return
    val renkler = MaterialTheme.colorScheme
    val mesgul = d is YazdirmaDurumu.Hazirlaniyor || d is YazdirmaDurumu.Gonderiliyor || d is YazdirmaDurumu.Bekleniyor
    Dialog(
        onDismissRequest = {
            if (!mesgul) {
                if (d is YazdirmaDurumu.Basarili) tamam() else model.yazdirmaDurumunuKapat()
            }
        },
        properties = DialogProperties(dismissOnBackPress = !mesgul, dismissOnClickOutside = !mesgul),
    ) {
        Surface(shape = RoundedCornerShape(28.dp), color = renkler.surfaceContainerHigh) {
            Column(
                // Küçük ekranda sayfa seçimi sığmazsa pencere kayar.
                Modifier.widthIn(min = 280.dp).verticalScroll(rememberScrollState()).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                when (d) {
                    is YazdirmaDurumu.Hazirlaniyor -> {
                        Text("Sayfalar hazırlanıyor", style = MaterialTheme.typography.titleLarge)
                        LinearProgressIndicator(
                            progress = { if (d.toplam > 0) d.sayfa.toFloat() / d.toplam else 0f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(if (d.sayfa > 0) "${d.sayfa} / ${d.toplam}" else " ", color = renkler.onSurfaceVariant)
                    }
                    is YazdirmaDurumu.Gonderiliyor -> {
                        Text(if (d.bilgisayara) "Bilgisayara gönderiliyor" else "Yazıcıya gönderiliyor", style = MaterialTheme.typography.titleLarge)
                        LinearProgressIndicator(progress = { d.yuzde / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("%${d.yuzde}", color = renkler.onSurfaceVariant)
                    }
                    YazdirmaDurumu.Bekleniyor -> {
                        Text("Bilgisayar yazdırıyor", style = MaterialTheme.typography.titleLarge)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("Cevap bekleniyor…", color = renkler.onSurfaceVariant)
                    }
                    is YazdirmaDurumu.Basiliyor -> {
                        Text("Yazdırılıyor", style = MaterialTheme.typography.titleLarge)
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text("${d.sayfa} sayfa · ${d.bilgisayar}", color = renkler.onSurfaceVariant)
                        TextButton(onClick = { model.yazdirmaDurumunuKapat() }) { Text("Kapat") }
                    }
                    is YazdirmaDurumu.Sorun -> {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = Amber, modifier = Modifier.size(48.dp))
                        Text(sorunBasligi(d.kod), style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
                        Text(sorunIpucu(d.kod), textAlign = TextAlign.Center, color = renkler.onSurfaceVariant)
                        LinearProgressIndicator(Modifier.fillMaxWidth(), color = Amber)
                        TextButton(onClick = { model.yazdirmaDurumunuKapat() }) { Text("Kapat") }
                    }
                    is YazdirmaDurumu.Basarili -> {
                        if (d.bilinmiyor && d.sorun.isNotEmpty()) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = Amber, modifier = Modifier.size(48.dp))
                        } else {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = Yesil, modifier = Modifier.size(64.dp))
                        }
                        Text(
                            when {
                                d.bilinmiyor -> "Bilgisayara gönderildi"
                                d.bilgisayar != null -> "Yazdırıldı"
                                else -> "Yazıcıya gönderildi"
                            },
                            style = MaterialTheme.typography.titleLarge,
                        )
                        Text("${d.sayfaSayisi} sayfa" + (d.bilgisayar?.let { " · $it" } ?: ""), color = renkler.onSurfaceVariant)
                        if (d.bilinmiyor) {
                            Text("Sonucu bilgisayardaki Çıktı'da görürsün.", textAlign = TextAlign.Center, color = renkler.onSurfaceVariant)
                        }
                        if (d.sorun.isNotEmpty()) {
                            Text(
                                "Arada ${sorunBasligi(d.sorun).lowercase(Locale("tr", "TR"))}. Eksik sayfa varsa seçip yeniden yazdır.",
                                textAlign = TextAlign.Center,
                                color = Amber,
                            )
                            SayfaSecimi(model, emptyList())
                        } else if (eksik) {
                            SayfaSecimi(model, emptyList())
                        }
                        if (d.sorun.isNotEmpty() || eksik) {
                            TextButton(onClick = tamam) { Text("Tamam") }
                        } else {
                            Button(onClick = tamam) { Text("Tamam") }
                        }
                        if (d.sorun.isEmpty() && !eksik && !model.sonIs?.indeksler.isNullOrEmpty()) {
                            TextButton(onClick = { eksik = true }) { Text("Eksik sayfa var") }
                        }
                    }
                    is YazdirmaDurumu.Yarim -> {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = renkler.error, modifier = Modifier.size(48.dp))
                        Text("Yarım kaldı", style = MaterialTheme.typography.titleLarge)
                        Text(
                            (if (d.sorun.isNotEmpty() && d.sorun != "ilerlemiyor") sorunBasligi(d.sorun) + ". " else "") +
                                "${d.basilan} / ${d.toplam} sayfa basıldı.",
                            textAlign = TextAlign.Center,
                            color = renkler.onSurfaceVariant,
                        )
                        SayfaSecimi(model, model.kalanSayfalar(d.basilan))
                        TextButton(onClick = { model.yazdirmaDurumunuKapat() }) { Text("Kapat") }
                    }
                    is YazdirmaDurumu.Hata -> {
                        Icon(Icons.Filled.Warning, contentDescription = null, tint = renkler.error, modifier = Modifier.size(48.dp))
                        Text("Yazdırılamadı", style = MaterialTheme.typography.titleLarge)
                        Text(d.mesaj, textAlign = TextAlign.Center, color = renkler.onSurfaceVariant)
                        Button(onClick = {
                            model.yazdirmaDurumunuKapat()
                            tekrar()
                        }, modifier = Modifier.fillMaxWidth()) { Text("Tekrar dene") }
                        if (d.yedekOner) {
                            OutlinedButton(onClick = {
                                model.yazdirmaDurumunuKapat()
                                model.sistemleYazdir(activity)
                            }, modifier = Modifier.fillMaxWidth()) { Text("Telefonun yazdırma ekranıyla") }
                        }
                        TextButton(onClick = { model.yazdirmaDurumunuKapat() }) { Text("Kapat") }
                    }
                    YazdirmaDurumu.Bos -> Unit
                }
            }
        }
    }
}

/** Yarım kalan ya da arada sorun olan işte yeniden yazdırılacak sayfaları seçme (belge açıksa). */
@Composable
private fun SayfaSecimi(model: AnaModel, ilkSecim: List<Int>) {
    val s = model.sonIs ?: return
    val sayfalar = s.indeksler.distinct().sorted().filter { it < model.sayfalar.size }
    if (sayfalar.isEmpty()) return
    var secili by remember(s, ilkSecim) { mutableStateOf(ilkSecim.toSet()) }
    LaunchedEffect(s) { model.onizlemeleriHazirla() }
    Text(
        if (ilkSecim.isEmpty()) "Yeniden yazdırılacak sayfalara dokun:" else "Eksik sayfalar seçili (değiştirebilirsin):",
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.fillMaxWidth(),
    )
    val izgara = rememberLazyGridState(initialFirstVisibleItemIndex = sayfalar.indexOfFirst { it in ilkSecim }.coerceAtLeast(0))
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        // En çok iki sıra tam görünür; daha çoksa üçüncü sıranın ucu görünür ki kaydırılabildiği anlaşılsın.
        val yanBosluk = 10.dp
        val altBosluk = 8.dp
        val sutun = ((maxWidth + yanBosluk) / (92.dp + yanBosluk)).toInt().coerceAtLeast(1)
        val kutu = (maxWidth - yanBosluk * (sutun - 1)) / sutun
        val satirBoyu = kutu * (297f / 210f) + 26.dp
        val satir = (sayfalar.size + sutun - 1) / sutun
        val yukseklik = if (satir <= 2) satirBoyu * satir + altBosluk * (satir - 1) else satirBoyu * 2.4f + altBosluk * 2
        LazyVerticalGrid(
            columns = GridCells.Fixed(sutun),
            state = izgara,
            horizontalArrangement = Arrangement.spacedBy(yanBosluk),
            verticalArrangement = Arrangement.spacedBy(altBosluk),
            modifier = Modifier.fillMaxWidth().height(yukseklik),
        ) {
            items(sayfalar, key = { it }) { i ->
                SecimKucugu(i, model.sayfalar.getOrNull(i)?.onizleme, i in secili) {
                    secili = if (i in secili) secili - i else secili + i
                }
            }
        }
    }
    Button(
        onClick = {
            model.yazdirmaDurumunuKapat()
            model.tekrarYazdir(secili.toList())
        },
        enabled = secili.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (secili.isEmpty()) "Sayfa seç" else "Seçilenleri yazdır (${secili.size})") }
}

/** Sayfa seçimindeki küçük görsel: dokununca seçilir ya da bırakılır. */
@Composable
private fun SecimKucugu(i: Int, resim: ImageBitmap?, secili: Boolean, tikla: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    val sekil = RoundedCornerShape(8.dp)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = tikla),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(210f / 297f)
                .clip(sekil)
                .background(Color.White)
                .border(if (secili) 2.5.dp else 1.dp, if (secili) renkler.primary else renkler.outlineVariant, sekil),
        ) {
            if (resim != null) {
                Image(resim, contentDescription = "Sayfa ${i + 1}", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            } else {
                CircularProgressIndicator(Modifier.align(Alignment.Center).size(20.dp), strokeWidth = 2.dp)
            }
            if (!secili) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.55f)))
            SecimIsareti(secili, Modifier.align(Alignment.TopEnd).padding(5.dp), boyut = 22.dp)
        }
        Text(
            "Sayfa ${i + 1}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (secili) FontWeight.SemiBold else FontWeight.Normal,
            color = if (secili) renkler.primary else renkler.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
        )
    }
}

private fun sorunBasligi(kod: String): String = when (kod) {
    "kagit-bitti" -> "Kâğıt bitti"
    "kagit-sikisti" -> "Kâğıt sıkıştı"
    "kapak" -> "Yazıcının kapağı açık"
    "kapali" -> "Yazıcı kapalı ya da bağlı değil"
    "ilerlemiyor" -> "Yazıcı ilerlemiyor"
    else -> "Yazıcı bekliyor"
}

private fun sorunIpucu(kod: String): String = when (kod) {
    "kagit-bitti" -> "Kâğıt koy ve yazıcının düğmesine bas; kalan sayfalar basılır."
    "kagit-sikisti" -> "Sıkışan kâğıdı çıkar ve yazıcının düğmesine bas."
    "kapak" -> "Kapağı kapat; yazdırma sürer."
    "kapali" -> "Yazıcıyı aç; iş sırada bekliyor."
    "ilerlemiyor" -> "Kâğıdı ve yazıcının ışıklarını kontrol et."
    else -> "Yazıcının ışıklarına ve kâğıda bak."
}

// ---------------------------------------------------------------- Yazıcı seçimi

@Composable
private fun YaziciEkrani(model: AnaModel, activity: ComponentActivity, geri: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    var adres by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        if (model.bulunanlar.isEmpty()) model.yaziciAra()
        if (model.yazici != null) model.yaziciyiKontrolEt()
        if (model.bilgisayarEslesti && model.bilgisayarDurumu !is BilgisayarDurumu.Hazir) model.bilgisayarYokla()
    }
    Scaffold(
        containerColor = renkler.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
                },
                title = { Text("Yazıcı") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = renkler.background),
            )
        },
    ) { ic ->
        LazyColumn(
            Modifier.fillMaxSize().padding(ic),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Text("İş bilgisayarı üzerinden", style = MaterialTheme.typography.titleSmall) }
            if (model.bilgisayarEslesti) {
                item { BilgisayarKarti(model, null) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { model.bilgisayarYokla() },
                            enabled = model.bilgisayarDurumu != BilgisayarDurumu.Kontrol,
                        ) { Text("Kontrol et") }
                        TextButton(onClick = { model.bilgisayarEslesmesiniKaldir() }) { Text("Eşleşmeyi kaldır") }
                    }
                }
            } else {
                item {
                    Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Wi-Fi gerekmez. Bilgisayarda Çıktı açık olmalı.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = renkler.onSurfaceVariant,
                            )
                            Button(onClick = { model.bilgisayarEslestir(activity) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(painterResource(R.drawable.ic_bilgisayar), contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Bilgisayarla eşleştir")
                            }
                        }
                    }
                }
            }
            item { Text("Aynı Wi-Fi'daki yazıcı", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 12.dp)) }
            item { YaziciKarti(model, null) }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Ağdaki yazıcılar", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    if (model.araniyor) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        TextButton(onClick = { model.yaziciAra() }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Yeniden ara")
                        }
                    }
                }
            }
            items(model.bulunanlar, key = { it.anahtar }) { b ->
                val secili = model.yazici?.let { b.ayni(it) } == true
                Card(
                    onClick = { model.yaziciSec(b) },
                    colors = CardDefaults.cardColors(
                        containerColor = if (secili) renkler.primaryContainer else renkler.surfaceContainerLow,
                    ),
                ) {
                    ListItem(
                        headlineContent = { Text(b.model ?: b.ad) },
                        supportingContent = { Text(b.host) },
                        leadingContent = { Icon(painterResource(R.drawable.ic_yazici), contentDescription = null) },
                        trailingContent = {
                            if (secili) Icon(Icons.Filled.Check, contentDescription = "Seçili", tint = renkler.primary)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    )
                }
            }
            if (!model.araniyor && model.bulunanlar.isEmpty()) {
                item {
                    Text(
                        "Yazıcı bulunamadı. Telefon ile yazıcı aynı Wi-Fi ağında olmalı.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = renkler.onSurfaceVariant,
                    )
                }
            }
            item {
                Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("IP adresiyle ekle", style = MaterialTheme.typography.titleSmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = adres,
                            onValueChange = { adres = it },
                            placeholder = { Text("192.168.1.50") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { model.yaziciElleEkle(adres) }, enabled = adres.isNotBlank()) { Text("Ekle") }
                    }
                }
            }
            item {
                OutlinedButton(
                    onClick = { model.testSayfasi() },
                    enabled = model.yazici != null || model.bilgisayarEslesti,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                ) { Text("Deneme sayfası yazdır") }
            }
        }
    }
}

// ---------------------------------------------------------------- Ayarlar

@Composable
private fun AyarlarEkrani(model: AnaModel, activity: ComponentActivity, geri: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    Scaffold(
        containerColor = renkler.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = geri) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
                },
                title = { Text("Ayarlar") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = renkler.background),
            )
        },
    ) { ic ->
        Column(
            Modifier.fillMaxSize().padding(ic).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Bolum("Yazıcı") {
                YolKarti(model) { model.git(Ekran.Yazici) }
            }
            Bolum("Varsayılan renk") {
                Secenekler(listOf("Siyah-beyaz", "Renkli"), if (model.renkli) 1 else 0, Modifier.fillMaxWidth()) {
                    model.varsayilanRenk(it == 1)
                }
            }
            Bolum("Yatay sayfanın üst kenarı") {
                Secenekler(listOf("Sola", "Sağa"), if (model.yatayYon == YatayYon.SAGA) 1 else 0, Modifier.fillMaxWidth()) {
                    model.yatayYonDegistir(if (it == 1) YatayYon.SAGA else YatayYon.SOLA)
                }
            }
            Bolum("Kenar boşluğu") {
                val secenek = listOf(3f, 5f, 10f)
                Secenekler(
                    secenek.map { "${it.toInt()} mm" },
                    secenek.indexOf(model.kenarMm).coerceAtLeast(0),
                    Modifier.fillMaxWidth(),
                ) { model.kenarDegistir(secenek[it]) }
            }
            Bolum("Uygulama") {
                GuncellemeSeridi(model, activity)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Sürüm ${BuildConfig.VERSION_NAME}", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    if (model.guncelleme == null) {
                        OutlinedButton(onClick = { model.guncellemeDenetle(sessiz = false) }) { Text("Güncellemeye bak") }
                    }
                }
            }
        }
    }
}

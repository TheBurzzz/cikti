package com.cikti.app.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cikti.app.AnaModel
import com.cikti.app.Ekran
import com.cikti.app.R
import com.cikti.app.tarama.TaramaIsi
import com.cikti.app.tarama.TaramaModeli
import com.cikti.app.tarama.TaramaModeli.Adim
import com.cikti.app.tarama.TaramaModeli.Durum
import com.cikti.app.tarama.TaramaModeli.KlasorDurumu
import com.cikti.app.tarama.TaramaSayfasi
import com.cikti.app.tarama.TaranmisSayfalar
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult

/** Ana ekrandaki büyük "Tara" kartı. */
@Composable
fun TaraKarti(model: AnaModel, activity: ComponentActivity) {
    val renkler = MaterialTheme.colorScheme
    Card(
        onClick = {
            if (!model.bilgisayarEslesti) {
                Toast.makeText(activity, "Önce bilgisayarla eşleştir", Toast.LENGTH_LONG).show()
                model.git(Ekran.Yazici)
            } else {
                model.git(Ekran.Tarama)
            }
        },
        modifier = Modifier.fillMaxWidth().height(170.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = renkler.primary, contentColor = renkler.onPrimary),
    ) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(26.dp)).background(renkler.onPrimary.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_tara), contentDescription = null, modifier = Modifier.size(28.dp))
            }
            Column {
                Text("Tara", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("OneDrive'a kaydet ve yazdır", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Ana ekranda: taranıp henüz yüklenmemiş modeller varsa hatırlatır. */
@Composable
fun BekleyenTaramalar(model: AnaModel) {
    val t = model.tarama
    val n = t.bekleyenler.size
    if (n == 0 || t.yukleniyor) return
    val renkler = MaterialTheme.colorScheme
    Card(
        onClick = { model.git(Ekran.Tarama) },
        colors = CardDefaults.cardColors(containerColor = renkler.tertiaryContainer, contentColor = renkler.onTertiaryContainer),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_tara), contentDescription = null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Yüklenmeyi bekleyen tarama: $n", fontWeight = FontWeight.SemiBold)
                Text(
                    t.bekleyenler.joinToString(", ") { it.ad },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text("Aç", fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaramaEkrani(model: AnaModel, activity: ComponentActivity, geri: () -> Unit) {
    val t = model.tarama
    val renkler = MaterialTheme.colorScheme
    val baslatici = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        t.taramaBitti(if (r.resultCode == Activity.RESULT_OK) GmsDocumentScanningResult.fromActivityResultIntent(r.data) else null)
    }
    LaunchedEffect(Unit) {
        t.ac()
        model.durumlariKontrolEt()
    }
    var silSor by remember { mutableStateOf(false) }
    val geriDon: () -> Unit = {
        when (t.adim) {
            Adim.Ad -> silSor = true
            Adim.Yukleme -> if (!t.yukleniyor) t.yuklemeyiKapat() else geri()
            Adim.Liste -> geri()
        }
    }
    BackHandler(onBack = geriDon)
    val tara: () -> Unit = { t.tarayiciyiAc(activity) { baslatici.launch(it) } }

    Scaffold(
        containerColor = renkler.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = geriDon) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
                },
                title = { Text("Tara") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = renkler.background),
            )
        },
    ) { ic ->
        Column(
            Modifier.fillMaxSize().padding(ic).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (t.adim) {
                Adim.Liste -> ListeAdimi(t, tara)
                Adim.Ad -> AdSor(t) { silSor = true }
                Adim.Yukleme -> YuklemeAdimi(t) {
                    t.yeniGrup()
                    geri()
                }
            }
        }
    }
    if (silSor) {
        AlertDialog(
            onDismissRequest = { silSor = false },
            title = { Text("Taranan sayfalar silinsin mi?") },
            text = { Text("Listeye eklenmedi.") },
            confirmButton = {
                TextButton(onClick = {
                    silSor = false
                    t.vazgec()
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { silSor = false }) { Text("Devam et") } },
        )
    }
}

// ---------------------------------------------------------------- Tara ve yazdır (kaydetmeden)

/** Ana ekrandan taranan sayfalar: tek dokunuşla döndürme, kopya, renk ve Yazdır. Hiçbir yere kaydedilmez. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TaraYazdirEkrani(model: AnaModel, activity: ComponentActivity) {
    val t = model.taraYazdir
    val s = t.sayfalar
    val renkler = MaterialTheme.colorScheme
    var silSor by remember { mutableStateOf(false) }
    val geriDon: () -> Unit = {
        if (t.yazdirildi || s.bos) model.taraYazdirKapat() else silSor = true
    }
    BackHandler(onBack = geriDon)
    LaunchedEffect(Unit) { model.durumlariKontrolEt() }

    Scaffold(
        containerColor = renkler.background,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = geriDon) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Geri") }
                },
                title = { Text("Tara ve yazdır") },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = renkler.background),
            )
        },
        bottomBar = {
            YazdirmaPaneli(model, t.kopya, { t.kopya = it }, t.renkli, { t.renkli = it }, s.sayfaSayisi) {
                model.taramayiYazdir()
            }
        },
    ) { ic ->
        Column(
            Modifier.fillMaxSize().padding(ic).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                Text("${s.sayfaSayisi} sayfa tarandı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Kaydedilmez, sadece yazdırılır", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
            }
            SayfaIzgarasi(s)
        }
    }
    YazdirmaPenceresi(model, activity, tamam = { model.taraYazdirKapat() }, tekrar = { model.taramayiYazdir() })
    if (silSor) {
        AlertDialog(
            onDismissRequest = { silSor = false },
            title = { Text("Taranan sayfalar silinsin mi?") },
            text = { Text("Yazdırılmadı.") },
            confirmButton = {
                TextButton(onClick = {
                    silSor = false
                    model.taraYazdirKapat()
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { silSor = false }) { Text("Devam et") } },
        )
    }
}

// ---------------------------------------------------------------- Liste: müşteri, grup, biriken modeller

@Composable
private fun ListeAdimi(t: TaramaModeli, tara: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    MusteriSecici(t)
    // Listeden seçilen grup, var olan klasöre eklemek için seçilmiş sayılır.
    OneriliAlan("Grup", t.grup, { t.grup = it }, t.gruplar, secildi = { t.grupSec(it) })

    val kg = TaramaSayfasi.katla(t.grup)
    if (t.grupSecimiGerekli) {
        GrupSecimKarti(t)
    } else if (kg.isNotEmpty() && t.klasorler.isNotEmpty() && t.musteri.isNotBlank()) {
        val b = if (t.grupVar) t.grupBilgisi(t.gruplar.first { TaramaSayfasi.katla(it) == kg }) else null
        Text(
            when {
                !t.grupVar -> "Yeni klasör açılacak."
                b != null -> "Var olan klasöre eklenecek (${b.pdf} PDF)."
                else -> "Var olan klasöre eklenecek."
            },
            style = MaterialTheme.typography.bodySmall,
            color = renkler.tertiary,
        )
    }
    when (val d = t.klasorDurumu) {
        KlasorDurumu.Aliniyor -> Text("Klasörler bilgisayardan alınıyor…", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
        is KlasorDurumu.Hata -> Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Klasörler alınamadı (${d.mesaj}).",
                style = MaterialTheme.typography.bodySmall,
                color = renkler.error,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { t.klasorleriYenile() }) { Text("Tekrar dene") }
        }
        else -> if (t.kok.isNotBlank()) {
            Text("Kayıt yeri: OneDrive › ${t.kok}", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
        }
    }

    val hazir = t.musteri.isNotBlank() && t.grup.isNotBlank() && !t.grupSecimiGerekli
    val liste = t.bekleyenler
    if (liste.isEmpty()) {
        Button(onClick = tara, enabled = hazir, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            Icon(painterResource(R.drawable.ic_tara), contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Model tara", fontSize = 16.sp)
        }
        return
    }

    Text("Taranan modeller (${liste.size})", style = MaterialTheme.typography.titleSmall)
    liste.forEach { ModelSatiri(t, it) }
    FilledTonalButton(onClick = tara, enabled = hazir, modifier = Modifier.fillMaxWidth().height(52.dp)) {
        Icon(painterResource(R.drawable.ic_tara), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Model tara")
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Yazdır", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Switch(checked = t.yazdir, onCheckedChange = { t.yazdir = it })
    }
    if (t.yazdir) KopyaSecici(t.kopya) { t.kopya = it.coerceIn(1, 20) }
    Button(onClick = { t.yukle() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
        Text(
            (if (t.yazdir) "OneDrive'a yükle ve yazdır" else "OneDrive'a yükle") + " (${liste.size})",
            fontSize = 16.sp,
        )
    }
}

/** Yazılan adla (ya da aynı grubun numaralı adıyla) klasör var: var olan klasöre mi, yeni klasöre mi konacak. */
@Composable
private fun GrupSecimKarti(t: TaramaModeli) {
    val renkler = MaterialTheme.colorScheme
    val benzer = t.benzerGruplar
    val yeni = t.yeniGrupAdi
    Card(colors = CardDefaults.cardColors(containerColor = renkler.tertiaryContainer, contentColor = renkler.onTertiaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (benzer.size == 1) "Bu adla klasör var" else "Bu grubun klasörleri var",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Text("Taranan modeller nereye konsun?", style = MaterialTheme.typography.bodySmall)
            benzer.forEach { g ->
                val b = t.grupBilgisi(g)
                Surface(
                    onClick = { t.grupSec(g) },
                    shape = RoundedCornerShape(12.dp),
                    color = renkler.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(g, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (b != null) {
                                Text(
                                    "${b.pdf} PDF" + (if (b.tarih.isNotBlank()) " · son: ${tarihYazisi(b.tarih)}" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = renkler.onSurfaceVariant,
                                )
                            }
                        }
                        Text("Buna ekle", color = renkler.primary, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            Button(onClick = { t.grupSec(yeni) }, modifier = Modifier.fillMaxWidth()) {
                Text("Yeni klasör: $yeni", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** "2026-11-12" → "bugün", "dün" ya da "12.11.2026". */
private fun tarihYazisi(t: String): String {
    val gun = runCatching { java.time.LocalDate.parse(t) }.getOrNull() ?: return t
    val bugun = java.time.LocalDate.now()
    return when (gun) {
        bugun -> "bugün"
        bugun.minusDays(1) -> "dün"
        else -> "%02d.%02d.%d".format(gun.dayOfMonth, gun.monthValue, gun.year)
    }
}

@Composable
private fun ModelSatiri(t: TaramaModeli, b: TaramaIsi) {
    val renkler = MaterialTheme.colorScheme
    var adlandir by remember { mutableStateOf(false) }
    var sil by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, top = 8.dp, bottom = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${b.ad}.pdf", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "${b.musteri} › ${b.grup} · ${b.sayfaSayisi} sayfa",
                    style = MaterialTheme.typography.bodySmall,
                    color = renkler.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { adlandir = true }) { Icon(Icons.Filled.Edit, contentDescription = "Adını değiştir") }
            IconButton(onClick = { sil = true }) { Icon(Icons.Filled.Delete, contentDescription = "Sil") }
        }
    }
    if (adlandir) {
        var yeni by remember { mutableStateOf(b.ad) }
        AlertDialog(
            onDismissRequest = { adlandir = false },
            title = { Text("PDF adı") },
            text = {
                OutlinedTextField(
                    value = yeni,
                    onValueChange = { yeni = it },
                    singleLine = true,
                    suffix = { Text(".pdf") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        t.yenidenAdlandir(b, yeni)
                        adlandir = false
                    },
                    enabled = TaramaSayfasi.adTemizle(yeni).isNotEmpty(),
                ) { Text("Kaydet") }
            },
            dismissButton = { TextButton(onClick = { adlandir = false }) { Text("Vazgeç") } },
        )
    }
    if (sil) {
        AlertDialog(
            onDismissRequest = { sil = false },
            title = { Text("${b.ad}.pdf silinsin mi?") },
            text = { Text("Henüz yüklenmedi.") },
            confirmButton = {
                TextButton(onClick = {
                    t.sil(b)
                    sil = false
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { sil = false }) { Text("Vazgeç") } },
        )
    }
}

/** Müşteri yazılmaz, bilgisayardaki klasörlerden seçilir: sık kullanılanlar en üstte. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MusteriSecici(t: TaramaModeli) {
    var acik by remember { mutableStateOf(false) }
    val liste = t.musteriler
    val ust = t.sikKullanilanSayisi
    ExposedDropdownMenuBox(expanded = acik && liste.isNotEmpty(), onExpandedChange = { acik = it }) {
        OutlinedTextField(
            value = t.musteri,
            onValueChange = {},
            readOnly = true,
            label = { Text("Müşteri") },
            placeholder = { Text(if (liste.isEmpty()) "Liste bilgisayardan bekleniyor" else "Seç") },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = acik) },
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = acik && liste.isNotEmpty(), onDismissRequest = { acik = false }) {
            liste.forEachIndexed { i, m ->
                if (i == ust && ust > 0) HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(m, fontWeight = if (i < ust) FontWeight.SemiBold else FontWeight.Normal) },
                    onClick = {
                        if (TaramaSayfasi.katla(m) != TaramaSayfasi.katla(t.musteri)) t.grup = ""
                        t.musteri = m
                        acik = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Taramadan sonra: sayfalar ve ad

@Composable
private fun AdSor(t: TaramaModeli, vazgec: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    Column {
        Text("${t.son.sayfaSayisi} sayfa tarandı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("${t.musteri} › ${t.grup}", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
    }
    SayfaIzgarasi(t.son)

    val odak = remember { FocusRequester() }
    OutlinedTextField(
        value = t.ad,
        onValueChange = { t.ad = it },
        label = { Text("PDF adı (model)") },
        suffix = { Text(".pdf") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { t.listeyeEkle() }),
        modifier = Modifier.fillMaxWidth().focusRequester(odak),
    )
    LaunchedEffect(Unit) { runCatching { odak.requestFocus() } }

    Button(
        onClick = { t.listeyeEkle() },
        enabled = TaramaSayfasi.adTemizle(t.ad).isNotEmpty() && !t.ekleniyor,
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        if (t.ekleniyor) {
            CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = renkler.onPrimary)
            Spacer(Modifier.width(10.dp))
        }
        Text("Listeye ekle", fontSize = 16.sp)
    }
    TextButton(onClick = vazgec, modifier = Modifier.fillMaxWidth()) { Text("Vazgeç") }
}

/** Taranan sayfalar; sayfaya ya da ↻ tuşuna bir dokunuş saat yönünde 90° döndürür. */
@Composable
private fun SayfaIzgarasi(t: TaranmisSayfalar) {
    val renkler = MaterialTheme.colorScheme
    val n = t.kucukler.size
    (0 until n).chunked(3).forEach { satir ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            satir.forEach { i ->
                Box(
                    Modifier.weight(1f).aspectRatio(1f).clip(RoundedCornerShape(12.dp))
                        .background(renkler.surfaceContainerHigh)
                        .clickable { t.dondur(i) },
                    contentAlignment = Alignment.Center,
                ) {
                    val b = t.kucukler.getOrNull(i)
                    if (b != null) {
                        Image(
                            bitmap = b,
                            contentDescription = "Sayfa ${i + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize().padding(6.dp)
                                .graphicsLayer { rotationZ = t.donusler.getOrElse(i) { 0 }.toFloat() },
                        )
                    } else {
                        CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    Text(
                        "${i + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                            .clip(RoundedCornerShape(6.dp)).background(renkler.surface.copy(alpha = 0.85f))
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                    )
                    FilledTonalIconButton(
                        onClick = { t.dondur(i) },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(4.dp).size(36.dp),
                    ) {
                        Icon(painterResource(R.drawable.ic_dondur), contentDescription = "Döndür", modifier = Modifier.size(20.dp))
                    }
                }
            }
            repeat(3 - satir.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

// ---------------------------------------------------------------- Yükleme

@Composable
private fun YuklemeAdimi(t: TaramaModeli, bitti: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    val liste = t.yuklenenler
    val hepsiTamam = liste.isNotEmpty() && liste.all { t.durumlar[it.no] is Durum.Tamam }
    Text(
        when {
            t.yukleniyor -> "Yükleniyor…"
            hepsiTamam -> "Hepsi OneDrive'a yüklendi"
            else -> "Bazıları yüklenemedi"
        },
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
    )
    liste.forEach { b ->
        Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${b.ad}.pdf", fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                when (val d = t.durumlar[b.no]) {
                    null, Durum.Sirada -> Text("Sırada", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
                    is Durum.Gonderiliyor -> {
                        Text("Bilgisayara gönderiliyor %${d.yuzde}", style = MaterialTheme.typography.bodySmall)
                        LinearProgressIndicator(progress = { d.yuzde / 100f }, modifier = Modifier.fillMaxWidth())
                    }
                    Durum.Bekleniyor -> {
                        Text(
                            if (t.yazdir) "Bilgisayar kaydediyor ve yazdırıyor…" else "Bilgisayar kaydediyor…",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    is Durum.Tamam -> {
                        SonucSatiri(true, "Kaydedildi", d.kayit)
                        if (d.yazdir) {
                            SonucSatiri(d.yazdirildi, if (d.yazdirildi) "Yazdırıldı" else "Yazdırılamadı", if (d.yazdirildi) "" else d.yazdirmaHata)
                        }
                    }
                    is Durum.Hata -> SonucSatiri(false, "Yüklenemedi", d.mesaj)
                }
            }
        }
    }
    if (t.yukleniyor) return
    if (hepsiTamam) {
        Button(onClick = { t.yeniGrup() }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text("Yeni grup tara", fontSize = 16.sp) }
        OutlinedButton(onClick = bitti, modifier = Modifier.fillMaxWidth()) { Text("Bitti") }
    } else {
        if (t.bekleyenler.isNotEmpty()) {
            Button(onClick = { t.yukle() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Tekrar yükle (${t.bekleyenler.size})", fontSize = 16.sp)
            }
        }
        OutlinedButton(onClick = { t.yuklemeyiKapat() }, modifier = Modifier.fillMaxWidth()) { Text("Listeye dön") }
    }
}

@Composable
private fun SonucSatiri(tamam: Boolean, baslik: String, ayrinti: String) {
    val renkler = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            if (tamam) Icons.Filled.CheckCircle else Icons.Filled.Warning,
            contentDescription = null,
            tint = if (tamam) Yesil else renkler.error,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Column {
            Text(baslik, fontWeight = FontWeight.Medium, style = MaterialTheme.typography.bodyMedium)
            if (ayrinti.isNotBlank()) Text(ayrinti, style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
        }
    }
}

/** Yazdıkça bilgisayardaki klasörlerden önerileri süzen alan; listede olmayan bir ad da yazılabilir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OneriliAlan(
    etiket: String,
    deger: String,
    degisti: (String) -> Unit,
    oneriler: List<String>,
    secildi: (String) -> Unit = degisti,
) {
    var acik by remember { mutableStateOf(false) }
    val k = TaramaSayfasi.katla(deger)
    val suzulmus = (if (k.isEmpty()) oneriler else oneriler.filter { TaramaSayfasi.katla(it).contains(k) })
        .filter { TaramaSayfasi.katla(it) != k }
        .take(60)
    val gorunur = acik && suzulmus.isNotEmpty()
    ExposedDropdownMenuBox(expanded = gorunur, onExpandedChange = { acik = it }) {
        OutlinedTextField(
            value = deger,
            onValueChange = {
                degisti(it)
                acik = true
            },
            label = { Text(etiket) },
            singleLine = true,
            trailingIcon = { if (oneriler.isNotEmpty()) ExposedDropdownMenuDefaults.TrailingIcon(expanded = gorunur) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = gorunur, onDismissRequest = { acik = false }) {
            suzulmus.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o) },
                    onClick = {
                        secildi(o)
                        acik = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

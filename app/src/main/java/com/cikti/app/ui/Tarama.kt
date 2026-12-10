package com.cikti.app.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import com.cikti.app.tarama.TaramaModeli.Gonderim
import com.cikti.app.tarama.TaramaModeli.KlasorDurumu
import com.cikti.app.tarama.TaramaSayfasi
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

/** Gönderilemeyen taramalar (bilgisayar kapalıydı, internet yoktu…): tekrar gönder ya da sil. */
@Composable
fun BekleyenTaramalar(model: AnaModel) {
    val t = model.tarama
    val liste = t.bekleyenler
    if (liste.isEmpty() || t.gonderiyor) return
    val renkler = MaterialTheme.colorScheme
    var silinecek by remember { mutableStateOf<TaramaIsi?>(null) }
    Card(colors = CardDefaults.cardColors(containerColor = renkler.errorContainer, contentColor = renkler.onErrorContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                if (liste.size == 1) "Gönderilemeyen tarama" else "Gönderilemeyen taramalar (${liste.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            liste.forEach { b ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("${b.ad}.pdf", maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                        Text(
                            "${b.musteri} › ${b.grup} · ${b.sayfaSayisi} sayfa",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    TextButton(onClick = {
                        t.bekleyeniGonder(b)
                        model.git(Ekran.Tarama)
                    }) { Text("Gönder") }
                    IconButton(onClick = { silinecek = b }) {
                        Icon(Icons.Filled.Delete, contentDescription = "Sil")
                    }
                }
            }
        }
    }
    silinecek?.let { b ->
        AlertDialog(
            onDismissRequest = { silinecek = null },
            title = { Text("Tarama silinsin mi?") },
            text = { Text("${b.ad}.pdf hiçbir yere kaydedilmedi.") },
            confirmButton = {
                TextButton(onClick = {
                    t.bekleyeniSil(b)
                    silinecek = null
                }) { Text("Sil") }
            },
            dismissButton = { TextButton(onClick = { silinecek = null }) { Text("Vazgeç") } },
        )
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
    val geriDon: () -> Unit = { if (t.adim == Adim.Ad) silSor = true else geri() }
    BackHandler(onBack = geriDon)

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
                Adim.Form -> TaramaFormu(t) { t.tarayiciyiAc(activity) { baslatici.launch(it) } }
                Adim.Ad -> AdSor(t) { silSor = true }
                Adim.Gonderim -> GonderimKarti(t, geri)
            }
        }
    }
    if (silSor) {
        AlertDialog(
            onDismissRequest = { silSor = false },
            title = { Text("Taranan sayfalar silinsin mi?") },
            text = { Text("Henüz kaydedilmedi.") },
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

@Composable
private fun TaramaFormu(t: TaramaModeli, baslat: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    OneriliAlan("Müşteri", t.musteri, { t.musteri = it }, t.musteriler)
    OneriliAlan("Grup", t.grup, { t.grup = it }, t.gruplar)

    val km = TaramaSayfasi.katla(t.musteri)
    val musteriVar = t.musteriler.any { TaramaSayfasi.katla(it) == km }
    val kg = TaramaSayfasi.katla(t.grup)
    val grupVar = t.gruplar.any { TaramaSayfasi.katla(it) == kg }
    val bilgi = when {
        t.klasorler.isEmpty() || km.isEmpty() -> null
        !musteriVar -> "Bu adda müşteri klasörü yok, yeni açılacak."
        kg.isNotEmpty() && !grupVar -> "Bu müşteride bu adda grup yok, yeni klasör açılacak."
        else -> null
    }
    if (bilgi != null) Text(bilgi, style = MaterialTheme.typography.bodySmall, color = renkler.tertiary)

    val durum = when (val d = t.klasorDurumu) {
        KlasorDurumu.Aliniyor -> "Klasörler bilgisayardan alınıyor…"
        is KlasorDurumu.Hata -> "Klasörler alınamadı (${d.mesaj}). Elle yazabilirsin."
        else -> if (t.kok.isNotBlank()) "Kayıt yeri: OneDrive › ${t.kok}" else null
    }
    if (durum != null) Text(durum, style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)

    Button(
        onClick = baslat,
        enabled = t.musteri.isNotBlank() && t.grup.isNotBlank(),
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Icon(painterResource(R.drawable.ic_tara), contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Taramaya başla", fontSize = 16.sp)
    }
}

@Composable
private fun AdSor(t: TaramaModeli, vazgec: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_tara), contentDescription = null, tint = renkler.primary)
            Spacer(Modifier.width(12.dp))
            Column {
                Text("${t.sayfaSayisi} sayfa tarandı", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${t.musteri} › ${t.grup}", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
            }
        }
    }
    val odak = remember { FocusRequester() }
    OutlinedTextField(
        value = t.ad,
        onValueChange = { t.ad = it },
        label = { Text("PDF adı") },
        suffix = { Text(".pdf") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { t.kaydetVeGonder() }),
        modifier = Modifier.fillMaxWidth().focusRequester(odak),
    )
    LaunchedEffect(Unit) { runCatching { odak.requestFocus() } }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Yazdır", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        Switch(checked = t.yazdir, onCheckedChange = { t.yazdir = it })
    }
    if (t.yazdir) KopyaSecici(t.kopya) { t.kopya = it.coerceIn(1, 20) }

    Button(
        onClick = { t.kaydetVeGonder() },
        enabled = TaramaSayfasi.adTemizle(t.ad).isNotEmpty(),
        modifier = Modifier.fillMaxWidth().height(56.dp),
    ) {
        Text(if (t.yazdir) "Kaydet ve yazdır" else "Kaydet", fontSize = 16.sp)
    }
    TextButton(onClick = vazgec, modifier = Modifier.fillMaxWidth()) { Text("Vazgeç") }
}

@Composable
private fun GonderimKarti(t: TaramaModeli, bitti: () -> Unit) {
    val renkler = MaterialTheme.colorScheme
    val g = t.gonderim
    val is_ = t.gonderilen
    Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (is_ != null) {
                Text("${is_.ad}.pdf", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("${is_.musteri} › ${is_.grup}", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
            }
            when (g) {
                Gonderim.Hazirlaniyor -> {
                    Text("Sayfalar hazırlanıyor…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is Gonderim.Gonderiliyor -> {
                    Text("Bilgisayara gönderiliyor")
                    LinearProgressIndicator(progress = { g.yuzde / 100f }, modifier = Modifier.fillMaxWidth())
                    Text("%${g.yuzde}", color = renkler.onSurfaceVariant)
                }
                Gonderim.Bekleniyor -> {
                    Text(if (is_?.yazdir == true) "Bilgisayar kaydediyor ve yazdırıyor…" else "Bilgisayar kaydediyor…")
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                is Gonderim.Bitti -> {
                    SonucSatiri(true, "OneDrive'a kaydedildi", g.kayit)
                    if (g.yazdir) {
                        SonucSatiri(
                            g.yazdirildi,
                            if (g.yazdirildi) "Yazdırıldı" else "Yazdırılamadı",
                            if (g.yazdirildi) "${g.sayfa} sayfa" else g.yazdirmaHata,
                        )
                    }
                }
                is Gonderim.Hata -> SonucSatiri(false, "Gönderilemedi", g.mesaj)
            }
        }
    }
    when (g) {
        is Gonderim.Bitti -> {
            Button(onClick = { t.yeniTarama() }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text("Yeni tarama", fontSize = 16.sp)
            }
            OutlinedButton(onClick = bitti, modifier = Modifier.fillMaxWidth()) { Text("Bitti") }
        }
        is Gonderim.Hata -> {
            if (g.saklandi && is_ != null) {
                Button(onClick = { t.bekleyeniGonder(is_) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Text("Tekrar gönder", fontSize = 16.sp)
                }
            }
            OutlinedButton(onClick = bitti, modifier = Modifier.fillMaxWidth()) { Text("Sonra") }
        }
        else -> Unit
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
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column {
            Text(baslik, fontWeight = FontWeight.SemiBold)
            if (ayrinti.isNotBlank()) Text(ayrinti, style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
        }
    }
}

/** Yazdıkça bilgisayardaki klasörlerden önerileri süzen alan; listede olmayan bir ad da yazılabilir. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OneriliAlan(etiket: String, deger: String, degisti: (String) -> Unit, oneriler: List<String>) {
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
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = gorunur, onDismissRequest = { acik = false }) {
            suzulmus.forEach { o ->
                DropdownMenuItem(
                    text = { Text(o) },
                    onClick = {
                        degisti(o)
                        acik = false
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

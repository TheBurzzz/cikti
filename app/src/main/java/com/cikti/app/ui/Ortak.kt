@file:OptIn(ExperimentalMaterial3Api::class)

package com.cikti.app.ui

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cikti.app.AnaModel
import com.cikti.app.BilgisayarDurumu
import com.cikti.app.R
import com.cikti.app.YaziciDurumu

/** [isaret]: seçilinin başında ✓ (dar yerlerde yazı sığsın diye kapatılabilir; seçili olan yine renkli). */
@Composable
fun Secenekler(
    secenekler: List<String>,
    secili: Int,
    modifier: Modifier = Modifier,
    isaret: Boolean = true,
    sec: (Int) -> Unit,
) {
    SingleChoiceSegmentedButtonRow(modifier) {
        secenekler.forEachIndexed { i, s ->
            SegmentedButton(
                selected = i == secili,
                onClick = { sec(i) },
                shape = SegmentedButtonDefaults.itemShape(i, secenekler.size),
                icon = { if (isaret) SegmentedButtonDefaults.Icon(i == secili) },
            ) {
                Text(s, maxLines = 1)
            }
        }
    }
}

@Composable
fun KopyaSecici(kopya: Int, degistir: (Int) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledTonalIconButton(onClick = { degistir(kopya - 1) }, enabled = kopya > 1) {
            Icon(painterResource(R.drawable.ic_eksi), contentDescription = "Azalt")
        }
        Text(
            "$kopya kopya",
            modifier = Modifier.padding(horizontal = 6.dp),
            style = MaterialTheme.typography.titleSmall,
        )
        FilledTonalIconButton(onClick = { degistir(kopya + 1) }, enabled = kopya < 20) {
            Icon(Icons.Filled.Add, contentDescription = "Artır")
        }
    }
}

@Composable
fun SecimIsareti(secili: Boolean, modifier: Modifier = Modifier, boyut: Dp = 28.dp) {
    val renkler = MaterialTheme.colorScheme
    if (secili) {
        Box(
            modifier.size(boyut).clip(CircleShape).background(renkler.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.Check, contentDescription = "Seçili", tint = renkler.onPrimary, modifier = Modifier.size(boyut * 0.64f))
        }
    } else {
        Box(
            modifier.size(boyut).clip(CircleShape).background(Color.White).border(2.dp, renkler.outline, CircleShape),
        )
    }
}

@Composable
fun DurumNoktasi(renk: Color) {
    Box(Modifier.size(9.dp).clip(CircleShape).background(renk))
}

/** Kayıtlı yazıcı ve durumu. [tikla] null ise tıklanamaz. */
@Composable
fun YaziciKarti(model: AnaModel, tikla: (() -> Unit)?) {
    val renkler = MaterialTheme.colorScheme
    val y = model.yazici
    val icerik: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(renkler.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_yazici), contentDescription = null, tint = renkler.onPrimaryContainer)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    y?.gorunenAd ?: "Yazıcı seçilmedi",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (y != null) YaziciDurumYazisi(model.yaziciDurumu, ayrinti = true)
                else Text("Dokun ve listeden seç", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
            }
            if (tikla != null) {
                Text(if (y == null) "Seç" else "Değiştir", color = renkler.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (tikla != null) {
        Card(onClick = tikla, colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) { icerik() }
    } else {
        Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) { icerik() }
    }
}

/** Ana ekranda ve ayarlarda: bilgisayar eşleştiyse onu, yoksa yazıcıyı gösterir. */
@Composable
fun YolKarti(model: AnaModel, tikla: () -> Unit) {
    if (model.bilgisayarEslesti) BilgisayarKarti(model, tikla) else YaziciKarti(model, tikla)
}

/** Eşleşmiş iş bilgisayarı (bilgisayardaki Çıktı) ve durumu. [tikla] null ise tıklanamaz. */
@Composable
fun BilgisayarKarti(model: AnaModel, tikla: (() -> Unit)?) {
    val renkler = MaterialTheme.colorScheme
    val icerik: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(renkler.primaryContainer),
                contentAlignment = Alignment.Center,
            ) {
                Icon(painterResource(R.drawable.ic_bilgisayar), contentDescription = null, tint = renkler.onPrimaryContainer)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    (model.bilgisayarAdi ?: "İş bilgisayarı") + " üzerinden",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BilgisayarDurumYazisi(model.bilgisayarDurumu, ayrinti = true)
            }
            if (tikla != null) {
                Text("Değiştir", color = renkler.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
    if (tikla != null) {
        Card(onClick = tikla, colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) { icerik() }
    } else {
        Card(colors = CardDefaults.cardColors(containerColor = renkler.surfaceContainerLow)) { icerik() }
    }
}

@Composable
fun BilgisayarDurumYazisi(d: BilgisayarDurumu, ayrinti: Boolean = false) {
    val renkler = MaterialTheme.colorScheme
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when (d) {
                BilgisayarDurumu.Eslesmedi, BilgisayarDurumu.Bilinmiyor -> Unit
                BilgisayarDurumu.Kontrol -> {
                    CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp)
                    Text("Bakılıyor…", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
                }
                is BilgisayarDurumu.Hazir -> {
                    DurumNoktasi(if (d.yaziciVar) Yesil else Amber)
                    Text(
                        if (d.yaziciVar) "Hazır" + (if (d.yazici.isNotBlank()) " · ${d.yazici}" else "") else "Bilgisayarda yazıcı seçili değil",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (d.yaziciVar) renkler.onSurfaceVariant else Amber,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BilgisayarDurumu.CevapYok -> {
                    DurumNoktasi(renkler.error)
                    Text("Cevap yok", style = MaterialTheme.typography.bodySmall, color = renkler.error)
                }
            }
        }
        if (ayrinti && d == BilgisayarDurumu.CevapYok) {
            Text(
                "Bilgisayar kapalı ya da Çıktı açık değil",
                style = MaterialTheme.typography.labelSmall,
                color = renkler.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun YaziciDurumYazisi(d: YaziciDurumu, ayrinti: Boolean = false) {
    val renkler = MaterialTheme.colorScheme
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            when (d) {
                YaziciDurumu.Bilinmiyor -> Unit
                YaziciDurumu.Kontrol -> {
                    CircularProgressIndicator(Modifier.size(10.dp), strokeWidth = 1.5.dp)
                    Text("Bakılıyor…", style = MaterialTheme.typography.bodySmall, color = renkler.onSurfaceVariant)
                }
                is YaziciDurumu.Hazir -> {
                    DurumNoktasi(if (d.sorun == null) Yesil else Amber)
                    Text(
                        d.sorun ?: "Hazır",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (d.sorun == null) renkler.onSurfaceVariant else Amber,
                    )
                }
                is YaziciDurumu.Ulasilamadi -> {
                    DurumNoktasi(renkler.error)
                    Text(
                        if (d.wifiYok) "Telefon Wi-Fi'a bağlı değil" else "Ulaşılamadı",
                        style = MaterialTheme.typography.bodySmall,
                        color = renkler.error,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        if (ayrinti && d is YaziciDurumu.Ulasilamadi && !d.wifiYok) {
            Text(
                d.neden,
                style = MaterialTheme.typography.labelSmall,
                color = renkler.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun GuncellemeSeridi(model: AnaModel, activity: Activity, modifier: Modifier = Modifier) {
    val b = model.guncelleme ?: return
    val indiriliyor = model.guncellemeIndiriliyor
    val renkler = MaterialTheme.colorScheme
    Card(
        modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = renkler.primaryContainer, contentColor = renkler.onPrimaryContainer),
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Yeni sürüm ${b.surum}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (indiriliyor != null) {
                    LinearProgressIndicator(
                        progress = { indiriliyor / 100f },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, end = 8.dp),
                    )
                } else if (b.notlar.isNotEmpty()) {
                    Text(b.notlar.joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(onClick = { model.guncellemeyiKur(activity) }, enabled = indiriliyor == null) {
                Text("Güncelle")
            }
        }
    }
}

@Composable
fun Bolum(baslik: String, icerik: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            baslik,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp),
        )
        icerik()
    }
}

@Composable
fun SatirIcerikli(tikla: () -> Unit, icerik: @Composable () -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = tikla)) { icerik() }
}

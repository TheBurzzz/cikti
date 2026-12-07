package com.cikti.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.content.IntentCompat
import com.cikti.app.ui.CiktiTema
import com.cikti.app.ui.Uygulama

class MainActivity : ComponentActivity() {
    private val model: AnaModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) niyetiIsle(intent)
        setContent {
            CiktiTema {
                Uygulama(model, this)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        niyetiIsle(intent)
    }

    private fun niyetiIsle(niyet: Intent?) {
        val uriler = niyet?.let { gelenUriler(it) } ?: return
        if (uriler.isNotEmpty()) model.belgeAc(uriler, paylasim = true)
    }
}

/** Paylaş / Birlikte aç ile gelen dosyalar. */
fun gelenUriler(niyet: Intent): List<Uri> {
    val liste = LinkedHashSet<Uri>()
    when (niyet.action) {
        Intent.ACTION_SEND ->
            IntentCompat.getParcelableExtra(niyet, Intent.EXTRA_STREAM, Uri::class.java)?.let { liste += it }
        Intent.ACTION_SEND_MULTIPLE ->
            IntentCompat.getParcelableArrayListExtra(niyet, Intent.EXTRA_STREAM, Uri::class.java)?.let { liste += it }
        Intent.ACTION_VIEW -> niyet.data?.let { liste += it }
        else -> return emptyList()
    }
    if (liste.isEmpty()) {
        niyet.clipData?.let { c -> for (i in 0 until c.itemCount) c.getItemAt(i).uri?.let { liste += it } }
    }
    return liste.toList()
}

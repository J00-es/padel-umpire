package app.padelumpire.wear

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * Shown when the watch app was installed on a phone (it then replaced the phone app, which has the same id).
 * Says how to get PadelPop for phones back: uninstall this one, then download PadelPop again from the site.
 */
@Composable
internal fun NotAWatch() {
    val ctx = LocalContext.current
    val lang = Locale.getDefault().language
    val (title, body, uninstall, site) = when (lang) {
        "es" -> listOf(
            "ESTA ES LA APP DEL RELOJ",
            "Este archivo es PadelPop para relojes Wear OS y ha sustituido a la app del móvil. Desinstálala y vuelve a instalar PadelPop para Android desde la web.",
            "1. DESINSTALAR",
            "2. ABRIR GOPADELPOP.VERCEL.APP",
        )
        "ca" -> listOf(
            "AQUESTA ÉS L'APP DEL RELLOTGE",
            "Aquest fitxer és PadelPop per a rellotges Wear OS i ha substituït l'app del mòbil. Desinstal·la-la i torna a instal·lar PadelPop per a Android des del web.",
            "1. DESINSTAL·LAR",
            "2. OBRIR GOPADELPOP.VERCEL.APP",
        )
        else -> listOf(
            "THIS IS THE WATCH APP",
            "This file is PadelPop for Wear OS watches, and it replaced the phone app. Uninstall it, then install PadelPop for Android again from the website.",
            "1. UNINSTALL",
            "2. OPEN GOPADELPOP.VERCEL.APP",
        )
    }
    fun open(i: Intent) = try { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: ActivityNotFoundException) {}
    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B0A16)).padding(28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BasicText(title, style = TextStyle(color = Color(0xFFFFD23F), fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
        Spacer(Modifier.height(16.dp))
        BasicText(body, style = TextStyle(color = Color.White, fontSize = 17.sp, textAlign = TextAlign.Center))
        Spacer(Modifier.height(28.dp))
        Button(uninstall) {
            // The app's settings page, where Uninstall is one tap.
            open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        }
        Spacer(Modifier.height(12.dp))
        Button(site) { open(Intent(Intent.ACTION_VIEW, Uri.parse("https://gopadelpop.vercel.app/"))) }
    }
}

@Composable
private fun Button(label: String, onClick: () -> Unit) {
    BasicText(
        label,
        Modifier.fillMaxWidth().background(Color(0xFF2D6BFF), RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 16.dp),
        style = TextStyle(color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
    )
}

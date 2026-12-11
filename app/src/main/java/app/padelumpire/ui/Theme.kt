package app.padelumpire.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** UI language, mirrored from settings. Reading it inside a composable recomposes on change. */
object UiLang { var current by androidx.compose.runtime.mutableStateOf(app.padelumpire.engine.Lang.EN) }
fun tr(en: String, es: String): String = UiLang.current.t(en, es)

object C {
    val Court = Color(0xFF0A3B2C)
    val CourtLight = Color(0xFF125A43)
    val CourtLine = Color(0xFF1E7A5C)
    val Ball = Color(0xFFE3F542)
    val Sky = Color(0xFF8FD8FF)
    val Text = Color(0xFFFFFFFF)
    val Dim = Color(0xFFB9D6CB)
    val Warn = Color(0xFFFF6B5B)
    val Ok = Color(0xFF5BE08A)
    val Amber = Color(0xFFFFC857)
}

@Composable
fun UmpireTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = C.Ball, onPrimary = Color.Black, secondary = C.Sky, onSecondary = Color.Black,
            background = C.Court, onBackground = C.Text, surface = C.CourtLight, onSurface = C.Text,
            surfaceVariant = C.CourtLight, onSurfaceVariant = C.Dim, error = C.Warn,
        ),
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides C.Text, content = content)
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = C.CourtLight),
        shape = RoundedCornerShape(16.dp),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = C.Ball, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            content()
        }
    }
}

@Composable
fun ToggleRow(label: String, checked: Boolean, sub: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 16.sp)
            if (sub != null) Text(sub, fontSize = 13.sp, color = C.Dim)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
fun BigButton(text: String, modifier: Modifier = Modifier, color: Color = C.Ball, textColor: Color = Color.Black,
              fontSize: androidx.compose.ui.unit.TextUnit? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = modifier.heightIn(min = 56.dp),
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = textColor),
        shape = RoundedCornerShape(14.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) { Text(text, fontSize = fontSize ?: if (text.length > 22) 15.sp else 18.sp, maxLines = if (fontSize != null) 1 else Int.MAX_VALUE, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
}

@Composable
fun BackBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBack) { Text(tr("‹ Back", "‹ Atrás"), fontSize = 18.sp, color = C.Ball) }
        Text(title, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 8.dp))
    }
}

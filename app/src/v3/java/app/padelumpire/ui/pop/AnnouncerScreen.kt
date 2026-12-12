package app.padelumpire.ui.pop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.padelumpire.AppSettings
import app.padelumpire.VoiceChoice
import app.padelumpire.engine.Announcement
import app.padelumpire.engine.Lang
import app.padelumpire.engine.Seg
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.EsportsBackground
import app.padelumpire.ui.v3.IText

/** One card of the announcer picker: which voice pack and, for the calm umpires, which language. */
data class PopVoice(val name: String, val voice: VoiceChoice, val lang: Lang?, val tagEn: String, val tagEs: String) {
    fun selected(s: AppSettings) = s.voice == voice && (lang == null || s.voiceLang == lang)
    fun pick(s: AppSettings): AppSettings = s.copy(voice = voice, voiceLanguage = lang ?: s.voiceLanguage)
    val tag get() = tr(tagEn, tagEs)

    /** The sample line in the card, and the clips that play it (short or full call style). */
    fun sample(short: Boolean, sayLang: Lang): Pair<String, Announcement> {
        val es = sayLang == Lang.ES
        return when {
            voice == VoiceChoice.ARENA -> if (short) {
                (if (es) "Cuarenta, cero. ¡TRIPLETE!" else "Forty, love. HAT TRICK!") to
                    Announcement(listOf(Seg("pts_3_0", if (es) "Cuarenta, cero." else "Forty, love."), Seg("hype_hat_trick", if (es) "¡Triplete!" else "Hat trick!")))
            } else {
                (if (es) "Cuarenta, cero. Sacan azules. ¡TRIPLETE!" else "Forty, love. Blue serves. HAT TRICK!") to
                    Announcement(listOf(Seg("pts_3_0", if (es) "Cuarenta, cero." else "Forty, love."), Seg("hype_hat_trick", if (es) "¡Triplete!" else "Hat trick!")))
            }
            voice == VoiceChoice.EMMA -> (if (es) "Iguales." else "Deuce.") to Announcement(listOf(Seg("deuce", if (es) "Iguales." else "Deuce.")))
            voice == VoiceChoice.MY_VOICE -> tr("Record about 40 short calls once.", "Graba unas 40 frases cortas una vez.") to Announcement(emptyList())
            else -> (if (es) "Treinta, quince." else "Thirty, fifteen.") to Announcement(listOf(Seg("pts_2_1", if (es) "Treinta, quince." else "Thirty, fifteen.")))
        }
    }

    companion object {
        val all = listOf(
            PopVoice("ARENA", VoiceChoice.ARENA, null, "HYPE ANNOUNCER · EN + ES", "LOCUTOR ÉPICO · EN + ES"),
            PopVoice("GEORGE", VoiceChoice.GEORGE, Lang.EN, "CALM UMPIRE · ENGLISH", "ÁRBITRO TRANQUILO · INGLÉS"),
            PopVoice("EMMA", VoiceChoice.EMMA, Lang.EN, "CALM UMPIRE · ENGLISH", "ÁRBITRA TRANQUILA · INGLÉS"),
            PopVoice("ÁLEX", VoiceChoice.GEORGE, Lang.ES, "ÁRBITRO · ESPAÑOL", "ÁRBITRO · ESPAÑOL"),
            PopVoice("DORA", VoiceChoice.EMMA, Lang.ES, "ÁRBITRA · ESPAÑOL", "ÁRBITRA · ESPAÑOL"),
            PopVoice("MY VOICE", VoiceChoice.MY_VOICE, null, "RECORD YOUR OWN CLIPS", "GRABA TUS PROPIOS CLIPS"),
        )
    }
}

/** Plays a card's sample in its own voice, without changing the setting. */
fun playSample(act: MainActivity, v: PopVoice) {
    val s = act.app.settings.value
    val lang = v.lang ?: s.voiceLang
    act.app.announcer.preview(v.sample(s.shortCalls, lang).second, v.voice, lang)
}

/** Announcer picker: SHORT / FULL calls and six voice cards with a sample each. */
@Composable
fun AnnouncerScreen(act: MainActivity, go: (Screen) -> Unit, onBack: () -> Unit) {
    val settings by act.app.settings.flow.collectAsStateWithLifecycle()
    val short = settings.shortCalls
    Box(Modifier.fillMaxSize()) {
        EsportsBackground()
        Column(Modifier.fillMaxSize().padding(horizontal = 10.dp)) {
            PopHeader(tr("ANNOUNCER", "LOCUTOR"), onBack) {
                IText(tr("CALLS", "FRASES"), 12.sp, color = E.Muted)
                Spacer(Modifier.width(10.dp))
                Row(Modifier.clip(CircleShape).background(P.Tile).padding(3.dp)) {
                    StyleChip(tr("SHORT", "CORTAS"), short) { act.app.settings.update { it.copy(shortCalls = true) } }
                    StyleChip(tr("FULL", "COMPLETAS"), !short) { act.app.settings.update { it.copy(shortCalls = false) } }
                }
            }
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val cols = if (maxWidth > maxHeight) 3 else 2
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PopVoice.all.chunked(cols).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            row.forEach { v -> VoiceCard(act, v, settings, Modifier.weight(1f), go) }
                            repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    IText(
                        if (short) tr("Short calls: just the score, plus one hype line on big moments with Arena.", "Frases cortas: solo el marcador, y una frase épica en los grandes momentos con Arena.")
                        else tr("Full calls: score plus who serves and from which side.", "Frases completas: marcador, quién saca y desde qué lado."),
                        12.sp, color = Color(0xFFE9E3FF), maxLines = 2, modifier = Modifier.padding(bottom = 10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun StyleChip(label: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(32.dp).clip(CircleShape).background(if (on) E.Volt else Color.Transparent)
            .clickable(role = Role.Button, onClick = onClick).semantics { selected = on }.padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { IText(label, 13.sp, color = if (on) E.VoltInk else E.Muted) }
}

@Composable
private fun VoiceCard(act: MainActivity, v: PopVoice, settings: AppSettings, modifier: Modifier, go: (Screen) -> Unit) {
    val sel = v.selected(settings)
    val shape = RoundedCornerShape(16.dp)
    val line = v.sample(settings.shortCalls, v.lang ?: settings.voiceLang).first
    Column(
        modifier.height(132.dp).clip(shape).background(if (sel) Color(0xF00B0A16) else Color(0xB30B0A16))
            .border(2.dp, if (sel) P.Yellow else E.Edge, shape)
            .clickable(role = Role.RadioButton, onClickLabel = tr("Use ", "Usar ") + v.name) { act.app.settings.update { v.pick(it) } }
            .semantics { selected = sel }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IText(if (v.voice == VoiceChoice.MY_VOICE) tr("MY VOICE", "MI VOZ") else v.name, 24.sp, modifier = Modifier.weight(1f))
            if (sel) IText(tr("SELECTED", "ELEGIDO"), 11.sp, color = P.Yellow)
        }
        IText(v.tag, 11.sp, color = E.Muted)
        IText("“$line”", 14.sp, color = Color(0xFFE9E3FF), weight = FontWeight.SemiBold, maxLines = 2, modifier = Modifier.weight(1f))
        val record = v.voice == VoiceChoice.MY_VOICE
        Row(
            Modifier.height(30.dp).clip(CircleShape).background(E.Chip)
                .clickable(role = Role.Button) { if (record) go(Screen.MyVoice) else playSample(act, v) }
                .semantics { contentDescription = (if (record) tr("Record ", "Grabar ") else tr("Play sample of ", "Escuchar ")) + v.name }
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayMark(Color.White, 10.dp)
            Spacer(Modifier.size(6.dp))
            IText(if (record) tr("RECORD", "GRABAR") else tr("SAMPLE", "MUESTRA"), 12.sp)
        }
    }
}

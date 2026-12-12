package app.padelumpire.ui.pop

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.engine.DeuceRule
import app.padelumpire.engine.Lineup
import app.padelumpire.engine.Side
import app.padelumpire.engine.Team
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen
import app.padelumpire.ui.tr
import app.padelumpire.ui.v3.AvatarLook
import app.padelumpire.ui.v3.E
import app.padelumpire.ui.v3.EsportsBackground
import app.padelumpire.ui.v3.FlatAvatar
import app.padelumpire.ui.v3.IText
import app.padelumpire.ui.v3.ProfileStore
import app.padelumpire.ui.v3.Rubik
import app.padelumpire.ui.v3.Slant

fun teamColor(t: Team) = if (t == Team.US) E.Blue else E.Red
fun teamDeep(t: Team) = if (t == Team.US) E.BlueDeep else E.RedDeep

fun setsLabel(n: Int) = when (n) {
    1 -> tr("1 SET", "1 SET")
    2 -> tr("BEST OF 3", "AL MEJOR DE 3")
    3 -> tr("BEST OF 5", "AL MEJOR DE 5")
    else -> if (n >= app.padelumpire.engine.MatchConfig.OPEN) tr("OPEN PLAY", "JUEGO LIBRE") else tr("BEST OF ${n * 2 - 1}", "AL MEJOR DE ${n * 2 - 1}")
}
fun ruleLabel(r: DeuceRule) = if (r == DeuceRule.ADVANTAGE) tr("ADVANTAGE", "VENTAJA") else tr("GOLDEN POINT", "PUNTO DE ORO")

/** Add players: four names (left = revés, right = drive), the match format, recent players, then START. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPlayersScreen(act: MainActivity, go: (Screen) -> Unit) {
    val s0 = act.app.settings.value
    var lineup by remember { mutableStateOf(s0.lineup) }
    var sets by remember { mutableStateOf(s0.setsToWin.takeIf { it in 1..3 } ?: 2) }
    var rule by remember { mutableStateOf(s0.deuceRule) }
    var first by remember { mutableStateOf(s0.firstServer) }
    val profile = remember { ProfileStore(act) }
    val recent = remember {
        val names = LinkedHashSet<String>()
        if (profile.name.isNotBlank()) names += profile.name.uppercase()
        for (r in act.app.store.history()) for (t in Team.entries) for (sd in Side.entries) r.lineup.name(t, sd).takeIf { it.isNotBlank() }?.let { names += it.uppercase() }
        names.toList()
    }
    val used = Team.entries.flatMap { t -> Side.entries.map { lineup.name(t, it).uppercase() } }.toSet()
    val chips = recent.filter { it !in used }.take(6)

    val formats: @Composable () -> Unit = {
        FormatChip(setsLabel(sets), sets != 1) { sets = if (sets >= 3) 1 else sets + 1 }
        FormatChip(ruleLabel(rule), rule == DeuceRule.GOLDEN_POINT) { rule = if (rule == DeuceRule.ADVANTAGE) DeuceRule.GOLDEN_POINT else DeuceRule.ADVANTAGE }
        FormatChip(if (first == Team.US) tr("BLUE SERVES FIRST", "SACAN AZULES") else tr("RED SERVES FIRST", "SACAN ROJOS"), true,
            if (first == Team.US) E.Blue else E.Red, E.Text) { first = first.other() }
    }
    val start = {
        act.app.settings.update { it.copy(lineup = lineup.withName(Team.US, Side.LEFT, lineup.usLeft).withName(Team.US, Side.RIGHT, lineup.usRight).withName(Team.THEM, Side.LEFT, lineup.themLeft).withName(Team.THEM, Side.RIGHT, lineup.themRight), setsToWin = sets, deuceRule = rule, firstServer = first) }
        go(Screen.Versus)
    }
    val bottom: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (chips.isNotEmpty()) IText(tr("RECENT", "RECIENTES"), 12.sp, color = E.Muted)
                chips.forEach { n ->
                    Box(
                        Modifier.height(36.dp).clip(RoundedCornerShape(18.dp)).background(E.Chip).clickable(role = Role.Button) {
                            val slot = listOf(Team.US to Side.LEFT, Team.US to Side.RIGHT, Team.THEM to Side.LEFT, Team.THEM to Side.RIGHT)
                                .firstOrNull { (t, sd) -> lineup.name(t, sd).isBlank() }
                            if (slot != null) lineup = lineup.withName(slot.first, slot.second, n)
                        }.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) { IText("+ $n", 13.sp) }
                }
            }
            Spacer(Modifier.width(8.dp))
            Box(Modifier.height(56.dp)) {
                Box(Modifier.matchParentSize().padding(top = 5.dp).clip(Slant).background(E.VoltShade))
                Row(
                    Modifier.height(51.dp).clip(Slant).background(E.Volt).clickable(role = Role.Button, onClick = start).padding(horizontal = 34.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { IText(tr("START", "EMPEZAR"), 24.sp, color = E.VoltInk); Spacer(Modifier.width(10.dp)); PlayMark(E.VoltInk, 20.dp) }
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        EsportsBackground(animate = false)
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > maxHeight
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp).then(if (wide) Modifier else Modifier.verticalScroll(rememberScrollState()))) {
                Row(Modifier.fillMaxWidth().padding(top = 12.dp).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                    BackSquare { go(Screen.Home) }
                    Spacer(Modifier.width(12.dp))
                    IText(tr("ADD PLAYERS", "JUGADORES"), 28.sp, glow = E.Violet, modifier = Modifier.weight(1f))
                    if (wide) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { formats() }
                }
                if (!wide) FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { formats() }
                Spacer(Modifier.height(10.dp))
                if (wide) Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    TeamCard(Team.US, lineup, first == Team.US, Modifier.weight(1f).fillMaxHeight()) { lineup = it }
                    TeamCard(Team.THEM, lineup, first == Team.THEM, Modifier.weight(1f).fillMaxHeight()) { lineup = it }
                } else Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TeamCard(Team.US, lineup, first == Team.US, Modifier.fillMaxWidth()) { lineup = it }
                    TeamCard(Team.THEM, lineup, first == Team.THEM, Modifier.fillMaxWidth()) { lineup = it }
                }
                Spacer(Modifier.height(6.dp))
                bottom()
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** Like [Lineup.withName] but keeps a space while you type ("ANA MARÍA"). */
private fun typed(l: Lineup, t: Team, sd: Side, n: String): Lineup = when (t) {
    Team.US -> if (sd == Side.LEFT) l.copy(usLeft = n) else l.copy(usRight = n)
    Team.THEM -> if (sd == Side.LEFT) l.copy(themLeft = n) else l.copy(themRight = n)
}

@Composable
fun BackSquare(onBack: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xB30B0A16))
            .clickable(onClickLabel = tr("Back", "Atrás"), onClick = onBack).semantics { contentDescription = tr("Back", "Atrás") },
        contentAlignment = Alignment.Center,
    ) { IText("‹", 28.sp) }
}

@Composable
private fun FormatChip(label: String, on: Boolean, bg: Color = E.Volt, ink: Color = E.VoltInk, onClick: () -> Unit) {
    Box(
        Modifier.height(36.dp).clip(Slant).background(if (on) bg else E.Chip).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) { IText(label, 13.sp, color = if (on) ink else E.Text) }
}

@Composable
private fun TeamCard(team: Team, lineup: Lineup, servesFirst: Boolean, modifier: Modifier, onChange: (Lineup) -> Unit) {
    val color = teamColor(team)
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xCC0B0A16)).border(3.dp, color, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            IText(if (team == Team.US) tr("TEAM BLUE", "EQUIPO AZUL") else tr("TEAM RED", "EQUIPO ROJO"), 22.sp, color = color, glow = color, modifier = Modifier.weight(1f))
            if (servesFirst) Row(
                Modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 10.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(E.Ball)); Spacer(Modifier.width(6.dp))
                IText(tr("SERVES FIRST", "SACA PRIMERO"), 12.sp)
            }
        }
        for (side in listOf(Side.LEFT, Side.RIGHT)) {
            val name = lineup.name(team, side)
            Row(verticalAlignment = Alignment.CenterVertically) {
                FlatAvatar(AvatarLook.forName(name.ifBlank { "${team.name}$side" }, color), 64.dp, bg = teamDeep(team), animate = false, description = name)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    IText(if (side == Side.LEFT) tr("LEFT · REVÉS", "IZQUIERDA · REVÉS") else tr("RIGHT · DRIVE", "DERECHA · DRIVE"), 11.sp, color = E.Muted)
                    NameField(name, tr("NAME", "NOMBRE")) { onChange(typed(lineup, team, side, it)) }
                }
            }
        }
    }
}

@Composable
private fun NameField(value: String, placeholder: String, onValue: (String) -> Unit) {
    BasicTextField(
        value = value, onValueChange = { onValue(it.uppercase().take(12)) }, singleLine = true, cursorBrush = SolidColor(E.Volt),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Next),
        textStyle = TextStyle(fontFamily = Rubik, fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, fontSize = 20.sp, color = E.Text),
        modifier = Modifier.fillMaxWidth().height(40.dp).semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)).background(E.Bg).border(2.dp, E.Edge, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) IText(placeholder, 20.sp, color = E.Dim)
                inner()
            }
        },
    )
}

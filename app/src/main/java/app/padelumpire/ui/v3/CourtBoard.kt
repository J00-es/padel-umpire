package app.padelumpire.ui.v3

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.padelumpire.engine.Team
import app.padelumpire.ui.tr

/**
 * The Court theme: the first app's scoreboard. Court green, Team A in ball yellow and Team B in sky blue, giant
 * points on each side, and in the middle the set, games, sets and the finished sets. Same taps as every theme.
 */
@Composable
fun CourtBoard(
    theme: BoardTheme,
    st: BoardState,
    portrait: Boolean,
    modifier: Modifier = Modifier,
    half: (Team) -> Modifier = { Modifier },
    extra: @Composable () -> Unit = {},
) {
    Box(modifier.fillMaxSize().background(theme.bg)) {
        if (portrait) Column(Modifier.fillMaxSize()) {
            CourtHalf(theme, st, Team.US, half(Team.US).fillMaxWidth().weight(1f))
            CourtMiddleRow(theme, st, extra)
            CourtHalf(theme, st, Team.THEM, half(Team.THEM).fillMaxWidth().weight(1f))
        } else Row(Modifier.fillMaxSize()) {
            CourtHalf(theme, st, Team.US, half(Team.US).weight(1f).fillMaxHeight())
            CourtMiddle(theme, st, extra)
            CourtHalf(theme, st, Team.THEM, half(Team.THEM).weight(1f).fillMaxHeight())
        }
    }
}

private fun heavy(size: TextUnit, color: Color, weight: FontWeight = FontWeight.Black) = TextStyle(
    fontWeight = weight, fontSize = size, color = color, fontFeatureSettings = "tnum", lineHeight = size,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

@Composable
private fun T(text: String, size: TextUnit, color: Color, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Black) =
    Text(text, modifier, style = heavy(size, color, weight), maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)

@Composable
private fun CourtHalf(theme: BoardTheme, st: BoardState, team: Team, modifier: Modifier) {
    val c = theme.team(team).stripe
    val serving = st.server == team
    val points = if (team == Team.US) st.pointsA else st.pointsB
    val name = if (team == Team.US) st.nameA else st.nameB
    val who = if (serving && st.serverName.isNotBlank() && st.serverName != name) st.serverName else ""
    Column(
        modifier.padding(10.dp).then(
            if (serving) Modifier.clip(RoundedCornerShape(18.dp)).background(c.copy(alpha = .10f)).border(3.dp, c.copy(alpha = .55f), RoundedCornerShape(18.dp))
            else Modifier,
        ).semantics { contentDescription = "$name, $points" + if (serving) tr(", serving", ", al saque") else "" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.padding(top = 12.dp).height(40.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (serving) Box(Modifier.size(26.dp).clip(CircleShape).background(c))
            val line = name + if (serving) " · " + (if (who.isNotEmpty()) "$who " + tr("SERVES", "SACA") else tr("SERVING", "SACA")) else ""
            Text(line, style = heavy(28.sp, c, FontWeight.Bold), maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            val density = LocalDensity.current
            // Two heavy digits are about 1.15 em wide: as big as the half allows, never touching its edges.
            val px = minOf(maxHeight.value * .92f, (maxWidth.value - 12f) / 1.2f)
            T(points, with(density) { px.dp.toSp() }, c)
        }
        // Where the serve goes from; the row is kept on both sides so the numbers stay the same size.
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            if (serving) st.box?.let { FromBox(theme, c, it) }
        }
    }
}

/** Landscape: the middle column, as on the first app. */
@Composable
private fun CourtMiddle(theme: BoardTheme, st: BoardState, extra: @Composable () -> Unit) {
    Column(
        Modifier.width(176.dp).fillMaxHeight().padding(vertical = 12.dp)
            .semantics { contentDescription = "Set ${st.setNumber}. Games ${st.gamesA} to ${st.gamesB}. Sets ${st.setsA} to ${st.setsB}" },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        T("Set ${st.setNumber}", 18.sp, theme.muted, weight = FontWeight.Bold)
        if (st.badge.isNotEmpty()) CourtBadge(theme, st.badge, Modifier.padding(top = 6.dp))
        Spacer(Modifier.weight(1f))
        T(tr("GAMES", "JUEGOS"), 15.sp, theme.muted, weight = FontWeight.Bold)
        Pair(theme, st.gamesA, st.gamesB, 64.sp)
        Spacer(Modifier.height(10.dp))
        T("SETS", 15.sp, theme.muted, weight = FontWeight.Bold)
        Pair(theme, st.setsA, st.setsB, 40.sp)
        if (st.history.isNotEmpty()) T(st.history, 17.sp, theme.cInk, Modifier.padding(top = 4.dp), weight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        extra()
    }
}

/** Portrait: the same, in one row between the halves. */
@Composable
private fun CourtMiddleRow(theme: BoardTheme, st: BoardState, extra: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp)
                .semantics { contentDescription = "Set ${st.setNumber}. Games ${st.gamesA} to ${st.gamesB}. Sets ${st.setsA} to ${st.setsB}" },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T("Set ${st.setNumber}", 16.sp, theme.muted, weight = FontWeight.Bold)
                if (st.history.isNotEmpty()) T(st.history, 15.sp, theme.cInk, Modifier.padding(top = 4.dp), weight = FontWeight.Bold)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T(tr("GAMES", "JUEGOS"), 13.sp, theme.muted, weight = FontWeight.Bold)
                Pair(theme, st.gamesA, st.gamesB, 46.sp)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                T("SETS", 13.sp, theme.muted, weight = FontWeight.Bold)
                Pair(theme, st.setsA, st.setsB, 30.sp)
            }
            extra()
        }
        if (st.badge.isNotEmpty()) CourtBadge(theme, st.badge, Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun Pair(theme: BoardTheme, a: Int, b: Int, size: TextUnit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        T("$a", size, theme.blue.stripe)
        T(" – ", size * .7f, theme.muted)
        T("$b", size, theme.red.stripe)
    }
}

@Composable
private fun CourtBadge(theme: BoardTheme, text: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(theme.serveBg).padding(horizontal = 10.dp, vertical = 4.dp)) {
        T(text, if (text.length > 11) 12.sp else 15.sp, theme.serveInk)
    }
}

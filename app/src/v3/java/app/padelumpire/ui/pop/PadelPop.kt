package app.padelumpire.ui.pop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen

/**
 * PadelPop's screens and how they connect:
 * Intro -> Home -> Add players -> VS -> Scoreboard. While playing: swipe up -> panel (Quit / Settings / hide)
 * -> Settings (Resume, Controls, Announcer, Match rules, New match, Your matches, Theme).
 * The older screens (history, analysis, help, sign-in, Fitbit, recording your voice, every setting) open from Match rules.
 */
object PadelPop {
    val start: Screen = Screen.Intro

    /** Home, or the paused settings: where the side screens go back to. */
    var hub: Screen by mutableStateOf(Screen.Home)

    /** Where the paused settings were opened from: the scoreboard, or Home when no match is on. */
    var pausedFrom: Screen by mutableStateOf(Screen.Score)

    /** Where the theme picker was opened from: the paused settings or Controls. */
    var themeFrom: Screen by mutableStateOf(Screen.Paused)

    private val own = setOf(
        Screen.Intro, Screen.Home, Screen.AddPlayers, Screen.Versus, Screen.Paused, Screen.Announcer, Screen.Controls, Screen.Rules, Screen.Theme,
    )

    fun handles(screen: Screen) = screen in own

    fun back(screen: Screen): Screen? = when (screen) {
        Screen.Intro, Screen.Home -> null
        Screen.AddPlayers -> Screen.Home
        Screen.Versus -> Screen.AddPlayers
        Screen.Score -> Screen.Paused
        Screen.Paused -> pausedFrom
        Screen.Theme -> themeFrom
        is Screen.Analysis -> Screen.Matches
        else -> hub
    }

    /** The older screens' "back to the score" goes back to where they were opened from. */
    fun redirect(from: Screen, to: Screen): Screen {
        if (to == Screen.Paused && (from == Screen.Score || from == Screen.Home)) pausedFrom = from
        if (to == Screen.Theme && from != Screen.Theme) themeFrom = from
        return route(from, to)
    }

    private fun route(from: Screen, to: Screen): Screen = when {
        to == Screen.NewMatch -> Screen.AddPlayers
        to == Screen.Score && from != Screen.Score && from !in own -> hub
        else -> to
    }

    @Composable
    fun Content(act: MainActivity, screen: Screen, go: (Screen) -> Unit) {
        when (screen) {
            Screen.Intro -> IntroScreen { go(Screen.Home) }
            Screen.Home -> { hub = Screen.Home; HomeScreen(act, go) }
            Screen.AddPlayers -> AddPlayersScreen(act, go)
            Screen.Versus -> VsClashScreen(act, go)
            Screen.Paused -> { hub = Screen.Paused; PausedScreen(act, go) }
            Screen.Announcer -> AnnouncerScreen(act, go) { go(hub) }
            Screen.Controls -> ControlsScreen(act, onTheme = { go(Screen.Theme) }) { go(hub) }
            Screen.Theme -> ThemePickerScreen(act) { go(themeFrom) }
            Screen.Rules -> RulesScreen(act, go)
            else -> {}
        }
    }
}

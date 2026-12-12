package app.padelumpire.ui.pop

import androidx.compose.runtime.Composable
import app.padelumpire.ui.MainActivity
import app.padelumpire.ui.Screen

/** The classic app has no PadelPop screens: everything stays as it was. (PadelPop lives in src/v3.) */
object PadelPop {
    val start: Screen = Screen.Score
    fun back(screen: Screen): Screen? = Screen.Score.takeIf { screen != Screen.Score }
    fun redirect(from: Screen, to: Screen): Screen = to
    fun handles(screen: Screen): Boolean = false

    @Composable
    fun Content(act: MainActivity, screen: Screen, go: (Screen) -> Unit) {}
}

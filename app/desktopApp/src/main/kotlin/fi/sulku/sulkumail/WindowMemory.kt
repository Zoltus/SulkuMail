package fi.sulku.sulkumail

import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.WindowState
import java.awt.GraphicsEnvironment
import java.awt.Rectangle
import java.util.prefs.Preferences

private const val DEFAULT_WIDTH = 1280
private const val DEFAULT_HEIGHT = 800

/** Remembers the window's position, size and whether it's maximized between runs. */
internal class WindowMemory(
    private val preferences: Preferences = Preferences.userRoot().node("fi/sulku/sulkumail/window"),
) {
    /** The window as it was left; centered if it's the first run or the screen it was on is gone. */
    fun load(): WindowState {
        val saved = Rectangle(
            preferences.getInt("x", Int.MIN_VALUE),
            preferences.getInt("y", Int.MIN_VALUE),
            preferences.getInt("width", DEFAULT_WIDTH),
            preferences.getInt("height", DEFAULT_HEIGHT),
        )
        val placement =
            if (preferences.getBoolean("maximized", false)) WindowPlacement.Maximized else WindowPlacement.Floating
        if (saved.isReachable()) {
            return WindowState(
                placement = placement,
                position = WindowPosition(saved.x.dp, saved.y.dp),
                size = DpSize(saved.width.dp, saved.height.dp),
            )
        }
        val screen = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        return WindowState(
            placement = placement,
            position = WindowPosition(Alignment.Center),
            size = DpSize(minOf(saved.width, screen.width).dp, minOf(saved.height, screen.height).dp),
        )
    }

    fun save(state: WindowState) {
        if (state.isMinimized) return // Windows moves a minimized window far off the screen.
        preferences.putBoolean("maximized", state.placement == WindowPlacement.Maximized)
        // Keeps the earlier bounds while maximized, for when it's restored.
        if (state.placement != WindowPlacement.Floating) return
        preferences.putInt("width", state.size.width.value.toInt())
        preferences.putInt("height", state.size.height.value.toInt())
        val position = state.position
        if (position is WindowPosition.Absolute) {
            preferences.putInt("x", position.x.value.toInt())
            preferences.putInt("y", position.y.value.toInt())
        }
    }

    /** Whether enough of the title bar is on a connected screen to drag the window by. */
    private fun Rectangle.isReachable(): Boolean {
        val titleBar = Rectangle(x, y, width, 30)
        return GraphicsEnvironment.getLocalGraphicsEnvironment().screenDevices.any { screen ->
            val visible = screen.defaultConfiguration.bounds.intersection(titleBar)
            visible.width >= 100 && visible.height >= 15
        }
    }
}

package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue

/** How many menus are open on top of the mail view. */
internal var webViewCovers by mutableIntStateOf(0)
    private set

/** Call it in a menu that opens on top of a mail. WebView2 is above everything Compose draws, so a picture replaces it meanwhile. */
@Composable
internal fun CoverWebView() = DisposableEffect(Unit) {
    webViewCovers++
    onDispose { webViewCovers-- }
}

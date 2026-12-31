package fi.sulku.sulkumail.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.round

/** Opens a menu where [content] is right-clicked, after [onOpen]. Its [items] call `close` when chosen. */
@Composable
fun RightClickMenu(
    items: @Composable ColumnScope.(close: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    onOpen: () -> Unit = {},
    content: @Composable () -> Unit,
) {
    var openAt by remember { mutableStateOf<IntOffset?>(null) }
    val currentOnOpen by rememberUpdatedState(onOpen)
    Box(
        modifier.pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    // Before the content gets it, which would take it for a normal click.
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    if (event.type != PointerEventType.Press || !event.buttons.isSecondaryPressed) continue
                    event.changes.forEach { it.consume() }
                    currentOnOpen()
                    openAt = event.changes.first().position.round()
                }
            }
        },
    ) {
        content()
        openAt?.let { position ->
            CoverWebView()
            // An empty box at the mouse, for the menu to open from.
            Box(Modifier.offset { position }) {
                DropdownMenu(expanded = true, onDismissRequest = { openAt = null }) { items { openAt = null } }
            }
        }
    }
}

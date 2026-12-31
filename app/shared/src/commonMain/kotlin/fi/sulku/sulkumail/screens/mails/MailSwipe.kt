package fi.sulku.sulkumail.screens.mails

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import compose.icons.FeatherIcons
import compose.icons.feathericons.Trash2
import kotlin.math.absoluteValue

/** Swiping [content] from right to left calls [onTrash]. The other way opens the side drawer. */
@Composable
internal fun SwipeToTrash(onTrash: () -> Unit, content: @Composable () -> Unit) {
    // Not saved, unlike rememberSwipeToDismissBoxState: a mail that couldn't be moved must come back in its place.
    val state = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, positionalThreshold = { it * 0.4f }) }
    var opensDrawer by remember { mutableStateOf(false) }
    SwipeToDismissBox(
        state = state,
        backgroundContent = {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.error).padding(horizontal = 25.dp), Alignment.CenterEnd) {
                Icon(FeatherIcons.Trash2, contentDescription = null, tint = MaterialTheme.colorScheme.onError)
            }
        },
        // For screen readers, which use swipes themselves.
        modifier = Modifier.semantics { customActions = listOf(CustomAccessibilityAction("Move to trash") { onTrash(); true }) }
            .onDragToEnd(LocalLayoutDirection.current) { opensDrawer = it },
        // Turned off, it lets go of the finger, and the drawer takes it. It would otherwise hold on to it without moving.
        gesturesEnabled = !opensDrawer,
        enableDismissFromStartToEnd = false,
        onDismiss = { onTrash() },
    ) {
        Box(Modifier.background(MaterialTheme.colorScheme.surface)) { content() }
    }
}

/** Tells when a finger starts to move towards the end of the line, and when it's lifted again. Only watches. */
private fun Modifier.onDragToEnd(direction: LayoutDirection, onChange: (Boolean) -> Unit) = pointerInput(direction) {
    val toEnd = if (direction == LayoutDirection.Ltr) 1 else -1
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        do {
            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id }
            val moved = change?.let { it.position - down.position } ?: Offset.Zero
            if (moved.x * toEnd > viewConfiguration.touchSlop && moved.x.absoluteValue > moved.y.absoluteValue) onChange(true)
        } while (change?.pressed == true)
        onChange(false)
    }
}

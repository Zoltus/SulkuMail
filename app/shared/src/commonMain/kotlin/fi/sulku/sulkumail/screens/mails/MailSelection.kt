package fi.sulku.sulkumail.screens.mails

import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isMetaPressed
import androidx.compose.ui.input.pointer.isShiftPressed
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fi.sulku.sulkumail.components.RightClickMenu
import fi.sulku.sulkumail.data.model.Mail
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/** The mails selected in a list on desktop, by [listKey], as rows move when new mail comes. */
@Stable
internal class MailSelection {
    var keys by mutableStateOf(emptySet<String>())
        private set

    /** The list itself, focused by a right click, which doesn't focus the row. */
    val listFocus = FocusRequester()

    private var listed by mutableStateOf(emptyList<Mail>())

    /** The selected mails, in the list's order. */
    val mails: List<Mail> get() = if (keys.isEmpty()) emptyList() else listed.filter { it.listKey in keys }

    /** Where [selectTo] starts from: the last mail clicked without Shift. */
    private var start: String? = null
    private var lastClick: Pair<String, TimeMark>? = null

    /** The row that a click gave the focus, with or without Shift. */
    private var clicked: String? = null

    /** Follows the list. Mail that isn't in it anymore is no longer selected. */
    fun update(listed: List<Mail>) {
        this.listed = listed
        if (keys.isNotEmpty()) keys = keys intersect listed.map { it.listKey }.toSet()
    }

    /** Selects the mail right away. Returns true if this makes a double click. */
    fun click(key: String): Boolean {
        val isDouble = lastClick?.let { (last, time) -> last == key && time.elapsedNow() < doubleClickTime } == true
        lastClick = if (isDouble) null else key to TimeSource.Monotonic.markNow()
        select(key)
        return isDouble
    }

    private fun select(key: String) {
        keys = setOf(key)
        start = key
        clicked = key
    }

    /** Adds the mail, or removes it if it's selected already. */
    fun toggle(key: String) {
        keys = if (key in keys) keys - key else keys + key
        start = key
        clicked = key
        lastClick = null
    }

    /** Selects everything from the last mail clicked to this one, instead of what was selected. */
    fun selectTo(key: String) {
        lastClick = null
        clicked = key
        val from = listed.indexOfFirst { it.listKey == start }
        val to = listed.indexOfFirst { it.listKey == key }
        if (from < 0 || to < 0) select(key)
        else keys = listed.subList(minOf(from, to), maxOf(from, to) + 1).map { it.listKey }.toSet()
    }

    /** The menu is for the selected mails, or only for this one if it isn't among them. */
    fun openMenu(key: String) {
        if (key !in keys) select(key)
        listFocus.requestFocus()
    }

    /** Before a key changes the selected mails: Tab goes to a row without selecting it, but a click has already decided. */
    fun chooseFocused(key: String) {
        if (key != clicked && key !in keys) select(key)
    }

    /** Selects the mail [step] rows further, and returns its place in the list. */
    fun move(step: Int): Int? {
        if (listed.isEmpty()) return null
        val from = listed.indexOfFirst { it.listKey == start }
        val to = if (from < 0) 0 else (from + step).coerceIn(listed.indices)
        select(listed[to].listKey)
        listFocus.requestFocus()
        return to
    }

    /** Hands those of the [chosen] mails that aren't in the trash yet to [onTrash], and selects the mail after them. */
    fun trash(chosen: List<Mail>, onTrash: (List<Mail>) -> Unit) {
        val leaving = chosen.filter { !it.isInTrash }.ifEmpty { return }
        val gone = leaving.map { it.listKey }.toSet()
        val next = listed.getOrNull(listed.indexOfLast { it.listKey in gone } + 1) ?: listed.lastOrNull { it.listKey !in gone }
        if (next == null) clear() else select(next.listKey)
        listFocus.requestFocus() // Their rows go, and the focus with them.
        onTrash(leaving)
    }

    fun clear() {
        keys = emptySet()
    }

    private companion object {
        val doubleClickTime = 500.milliseconds
    }
}

/**
 * For the list: the arrows move the selection, Delete calls [onTrash], Enter [onOpen] and Escape clears, while the list
 * or a row is focused. So not while the search field is typed in.
 */
@Composable
internal fun Modifier.selectionKeys(
    selection: MailSelection,
    list: LazyListState,
    onOpen: (Mail) -> Unit,
    onTrash: (List<Mail>) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    fun move(step: Int) {
        val index = selection.move(step) ?: return
        scope.launch { list.show(index) }
    }
    return focusRequester(selection.listFocus).onKeyEvent {
        if (it.type != KeyEventType.KeyDown) return@onKeyEvent false
        when {
            it.key == Key.DirectionDown -> move(1)
            it.key == Key.DirectionUp -> move(-1)
            selection.keys.isEmpty() -> return@onKeyEvent false
            it.key == Key.Delete -> selection.trash(selection.mails, onTrash)
            it.key == Key.Escape -> selection.clear()
            it.isEnter && selection.keys.size == 1 -> selection.mails.forEach(onOpen)
            else -> return@onKeyEvent false
        }
        true
    }.focusable()
}

/** Scrolls only as far as it takes to show the whole row. */
private suspend fun LazyListState.show(index: Int) {
    val rows = layoutInfo.visibleItemsInfo.ifEmpty { return }
    val row = rows.find { it.index == index }
    val height = layoutInfo.viewportEndOffset
    when {
        row == null && index > rows.last().index -> scrollToItem(index, rows.last().size - height)
        row == null || row.offset < 0 -> scrollToItem(index)
        row.offset + row.size > height -> scrollBy((row.offset + row.size - height).toFloat())
    }
}

/** A [row] of the list that can be selected, with a right-click menu for the selected mails. */
@Composable
internal fun SelectableRow(
    mail: Mail,
    selection: MailSelection,
    actions: MailActions,
    onTrash: (List<Mail>) -> Unit,
    row: @Composable (clicks: Modifier) -> Unit,
) = RightClickMenu(
    items = { close -> MailMenu(selection.mails, actions, onTrash = { selection.trash(it, onTrash) }, close) },
    onOpen = { selection.openMenu(mail.listKey) },
) { row(Modifier.selectable(mail.listKey, selection, onOpen = { actions.open(mail) })) }

private val KeyEvent.isEnter get() = key == Key.Enter || key == Key.NumPadEnter

/**
 * A row that a click selects, and a double click or Enter opens. Ctrl (or Cmd) and a click adds or removes it, and
 * Shift and a click selects all the way to it.
 */
@Composable
private fun Modifier.selectable(key: String, selection: MailSelection, onOpen: () -> Unit): Modifier {
    val color = MaterialTheme.colorScheme.primary
    val window = LocalWindowInfo.current
    return semantics { selected = key in selection.keys }
        // Read only when drawing, so selecting doesn't build any row again.
        .drawBehind {
            if (key !in selection.keys) return@drawBehind
            drawRect(color, alpha = 0.2f)
            drawRect(color, size = Size(4.dp.toPx(), size.height))
        }
        .clickable {
            val pressed = window.keyboardModifiers
            when {
                pressed.isShiftPressed -> selection.selectTo(key)
                pressed.isCtrlPressed || pressed.isMetaPressed -> selection.toggle(key)
                selection.click(key) -> onOpen()
            }
        }
        // Gets keys before clickable, which would take Enter for a click.
        .onKeyEvent {
            if (it.isEnter && it.type == KeyEventType.KeyDown) onOpen()
            if (it.key == Key.Delete) selection.chooseFocused(key)
            it.isEnter
        }
}

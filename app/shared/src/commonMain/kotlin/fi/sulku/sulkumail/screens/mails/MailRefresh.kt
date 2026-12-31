package fi.sulku.sulkumail.screens.mails

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import fi.sulku.sulkumail.isDesktop

/** On phones, pulling the [list] down calls [onRefresh], unless it's null. A mouse wheel would pull it too, so not on desktop. */
@Composable
internal fun PullToRefresh(isRefreshing: Boolean, onRefresh: (() -> Unit)?, list: @Composable () -> Unit) {
    if (isDesktop) list()
    else PullToRefreshBox(isRefreshing, onRefresh = { onRefresh?.invoke() }, enabled = onRefresh != null) { list() }
}

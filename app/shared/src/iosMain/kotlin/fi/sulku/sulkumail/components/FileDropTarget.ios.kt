package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.vinceglb.filekit.PlatformFile

@Composable
actual fun Modifier.fileDropTarget(onDrop: (List<PlatformFile>) -> Unit): Modifier = this

package fi.sulku.sulkumail.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.vinceglb.filekit.PlatformFile

/** Hands files dragged here from other programs to [onDrop]. Only on desktop; phones choose files from a list. */
@Composable
expect fun Modifier.fileDropTarget(onDrop: (List<PlatformFile>) -> Unit): Modifier

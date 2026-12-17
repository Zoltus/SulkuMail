package fi.sulku.sulkumail.data

import io.github.vinceglb.filekit.PlatformFile

/** iOS can't run programs from files, so there's no mark to set. */
actual fun PlatformFile.markAsDownloaded() = Unit

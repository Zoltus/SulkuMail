package fi.sulku.sulkumail.data

import io.github.vinceglb.filekit.PlatformFile

/** Android asks before installing an app from any file, so there's no mark to set. */
actual fun PlatformFile.markAsDownloaded() = Unit

package fi.sulku.sulkumail.data

import io.github.vinceglb.filekit.PlatformFile

/**
 * Marks a saved attachment as coming from the internet, like browsers do, so the system checks it
 * or warns before it's opened. Does nothing where the system has no such mark.
 */
expect fun PlatformFile.markAsDownloaded()

package fi.sulku.sulkumail.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileProtectionCompleteUntilFirstUserAuthentication
import platform.Foundation.NSFileProtectionKey
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

/**
 * Where the app keeps its files. New ones get the folder's protection: they can be read once the phone has been
 * unlocked after a restart, so also by the mail check while it's locked. It's left out of backups, like on Android:
 * the keys never leave this phone, so on another one the files would be useless.
 */
@OptIn(ExperimentalForeignApi::class)
internal val dataDirectory: String by lazy {
    val files = NSFileManager.defaultManager
    val parent = files.URLsForDirectory(NSApplicationSupportDirectory, NSUserDomainMask).first() as NSURL
    val directory = checkNotNull(parent.URLByAppendingPathComponent("SulkuMail", isDirectory = true))
    val path = checkNotNull(directory.path)
    val created = files.createDirectoryAtPath(
        path,
        withIntermediateDirectories = true,
        attributes = mapOf(NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication),
        error = null,
    )
    check(created) { "Could not create the folder for mail: $path" }
    directory.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    path
}

package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable

/**
 * A downloaded message body: plain [text] (search, previews), [html] when the mail has it, and [attachments].
 * [senderCheckFailed] is the mail service's verdict on the sender's address.
 */
data class MailContent(
    val text: String,
    val html: String? = null,
    val attachments: List<Attachment> = emptyList(),
    val senderCheckFailed: Boolean = false,
)

/** An attachment's details; the file itself is downloaded when it's saved. */
@Serializable
data class Attachment(val id: String, val name: String, val mimeType: String, val size: Long) {
    /**
     * [name] as a safe file name. The sender chooses it, so it could hold a path or invisible
     * characters that make `report[U+202E]fdp.exe` look like a PDF, or enough spaces to push the
     * `.exe` out of sight. A long one is cut in the middle: systems refuse it, and its end tells the type.
     */
    val fileName: String
        get() = name.replace(unsafeInFileNames, "_").replace(spaces, " ").trim(' ', '.').ifEmpty { "attachment" }
            .let { if (it.length > MAX_NAME) it.take(MAX_NAME / 2) + "..." + it.takeLast(MAX_NAME / 2) else it }

    /** Opening it can run a program or script: the usual ways to spread viruses and fake sign-in pages. */
    val isRisky: Boolean
        get() = fileName.substringAfterLast('.', "").lowercase() in riskyTypes
}

private const val MAX_NAME = 150

private val riskyTypes = setOf(
    // Windows programs, scripts, shortcuts and disk images
    "exe", "com", "scr", "pif", "cpl", "msi", "msix", "appx", "bat", "cmd", "ps1", "vbs", "vbe", "js", "jse", "wsf",
    "hta", "chm", "reg", "lnk", "url", "iso", "img", "vhd", "vhdx",
    "msp", "mst", "msc", "msixbundle", "appxbundle", "appinstaller", "application", "psm1", "wsh", "ws", "vb", "inf", "scf",
    "dll", "ps1xml", "gadget", "settingcontent-ms", "diagcab", "theme", "themepack", "website", "xbap", "vsto", "wim",
    // Remote desktop connections, and searches that open a folder on someone else's server
    "rdp", "library-ms", "search-ms", "searchconnector-ms",
    // Other systems, and Java
    "jar", "jnlp", "apk", "dmg", "pkg", "command", "sh", "run", "desktop", "appimage", "deb", "rpm", "webloc", "terminal", "workflow", "py", "pyw",
    // Archives: they hide what's inside, and with a password also from the mail service's virus scan
    "zip", "7z", "rar", "cab", "tar", "gz", "tgz", "bz2", "xz", "ace", "arj",
    // Office files with macros, add-ins or embedded files, and web pages
    "docm", "dotm", "xlsm", "xltm", "xlam", "xlsb", "xll", "pptm", "potm", "ppam", "ppsm", "one", "iqy", "slk",
    "doc", "dot", "xls", "xlt", "xla", "ppt", "pps", "pot", "ppa", "rtf", "pub", "mdb", "accdb", "accde", "accdr",
    "html", "htm", "xhtml", "shtml", "mht", "mhtml", "svg",
)

/** Also letters and symbols that look like a space. */
private val spaces = Regex("""[ \u00A0\u115F\u1160\u1680\u2000-\u200A\u2028\u2029\u202F\u205F\u2800\u3000\u3164\uFFA0]+""")
private val unsafeInFileNames = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F-\u009F\u00AD\u061C\u180E\u200B-\u200F\u202A-\u202E\u2060-\u206F\uFEFF]""")

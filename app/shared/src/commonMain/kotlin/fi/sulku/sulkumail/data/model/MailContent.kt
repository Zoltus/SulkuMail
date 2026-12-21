package fi.sulku.sulkumail.data.model

import kotlinx.serialization.Serializable

/** A downloaded message body: plain [text] (search, previews), [html] when the mail has it, and [attachments]. */
data class MailContent(
    val text: String,
    val html: String? = null,
    val attachments: List<Attachment> = emptyList(),
)

/** An attachment's details; the file itself is downloaded when it's saved. */
@Serializable
data class Attachment(val id: String, val name: String, val mimeType: String, val size: Long) {
    /**
     * [name] as a safe file name. The sender chooses it, so it could hold a path or invisible
     * characters that make `report[U+202E]fdp.exe` look like a PDF, or enough spaces to push the
     * `.exe` out of sight.
     */
    val fileName: String
        get() = name.replace(unsafeInFileNames, "_").replace(spaces, " ").trim(' ', '.').ifEmpty { "attachment" }

    /** Opening it can run a program or script: the usual ways to spread viruses and fake sign-in pages. */
    val isRisky: Boolean
        get() = fileName.substringAfterLast('.', "").lowercase() in riskyTypes
}

private val riskyTypes = setOf(
    // Windows programs, scripts, shortcuts and disk images
    "exe", "com", "scr", "pif", "cpl", "msi", "msix", "appx", "bat", "cmd", "ps1", "vbs", "vbe", "js", "jse", "wsf",
    "hta", "chm", "reg", "lnk", "url", "iso", "img", "vhd", "vhdx",
    "msp", "mst", "msc", "msixbundle", "appxbundle", "appinstaller", "application", "psm1", "wsh", "ws", "vb", "inf", "scf",
    // Remote desktop connections, and searches that open a folder on someone else's server
    "rdp", "library-ms", "search-ms",
    // Other systems, and Java
    "jar", "jnlp", "apk", "dmg", "pkg", "command", "sh", "run", "desktop", "appimage", "deb", "rpm",
    // Office files with macros, add-ins or embedded files, and web pages
    "docm", "dotm", "xlsm", "xltm", "xlam", "xlsb", "xll", "pptm", "potm", "ppam", "ppsm", "one", "iqy", "slk",
    "html", "htm", "xhtml", "shtml", "mht", "mhtml", "svg",
)

private val spaces = Regex("""[ \u00A0\u2000-\u200A\u3000]+""")
private val unsafeInFileNames = Regex("""[\\/:*?"<>|\u0000-\u001F\u007F\u200B-\u200F\u202A-\u202E\u2066-\u2069]""")

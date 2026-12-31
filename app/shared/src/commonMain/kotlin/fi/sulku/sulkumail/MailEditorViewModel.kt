package fi.sulku.sulkumail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.savedstate.SavedState
import androidx.savedstate.serialization.decodeFromSavedState
import androidx.savedstate.serialization.encodeToSavedState
import fi.sulku.sulkumail.auth.MailProvider
import fi.sulku.sulkumail.data.model.MAX_FILES_SIZE
import fi.sulku.sulkumail.data.model.OutgoingFile
import fi.sulku.sulkumail.data.model.OutgoingMail
import fi.sulku.sulkumail.data.model.User
import fi.sulku.sulkumail.data.model.UserId
import fi.sulku.sulkumail.data.model.parseRecipients
import fi.sulku.sulkumail.data.remote.outgoingFile
import fi.sulku.sulkumail.data.repositories.MailSyncRepository
import io.github.vinceglb.filekit.PlatformFile
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import org.koin.core.annotation.KoinViewModel
import kotlin.time.Duration.Companion.seconds

/** What's written in the editor. [from] is null until there's an account. */
@Serializable
data class MailDraft(
    val from: UserId? = null,
    val to: String = "",
    val cc: String = "",
    val bcc: String = "",
    val subject: String = "",
    val body: String = "",
    @Transient val files: List<OutgoingFile> = emptyList(),
) {
    val isEmpty get() = copy(from = null) == MailDraft()

    /** The chosen account, or the first one for a new mail. A written one never moves to another account by itself. */
    fun sender(users: List<User>): User? = users.find { it.id == from } ?: users.firstOrNull().takeIf { from == null || isEmpty }
}

/** What the app should do with the editor, wherever the user is now. */
enum class EditorEvent { CLOSE, SHOW }

/** What Android keeps of the draft when it closes the app in the background. It may not read the files again later. */
@Serializable
private class SavedDraft(val draft: MailDraft, val hadFiles: Boolean)

private const val DRAFT = "draft"

/** Android crashes the app if it has to keep too much. */
private const val MAX_SAVED = 100_000

/** The one new mail being written. It's kept until it's sent or discarded, or the user closes the app. */
@KoinViewModel
class MailEditorViewModel(private val mailSync: MailSyncRepository, savedState: SavedStateHandle) : ViewModel() {

    /** Compose state, so the fields get every key press at once. */
    var draft by mutableStateOf(MailDraft())
        private set

    val sendState: StateFlow<SyncState>
        field = MutableStateFlow<SyncState>(SyncState.Idle)

    /** Files that were chosen are being looked up, which can take a while if they're online. */
    var isAddingFiles by mutableStateOf(false)
        private set

    /** Why the last chosen files weren't all attached. */
    var fileError by mutableStateOf<String?>(null)
        private set

    private var adding: Job? = null

    val events: ReceiveChannel<EditorEvent>
        field = Channel<EditorEvent>(Channel.UNLIMITED)

    init {
        savedState.get<SavedState>(DRAFT)?.let { decodeFromSavedState<SavedDraft>(it) }?.let {
            draft = it.draft
            if (it.hadFiles) fileError = "Attach your files again: they were lost when the app was closed."
        }
        savedState.setSavedStateProvider(DRAFT) {
            val fits = draft.run { to.length + cc.length + bcc.length + subject.length + body.length } <= MAX_SAVED
            encodeToSavedState(SavedDraft(if (fits) draft else MailDraft(), hadFiles = fits && draft.files.isNotEmpty()))
        }
    }

    fun edit(change: (MailDraft) -> MailDraft) {
        if (sendState.value != SyncState.Syncing) draft = change(draft)
    }

    /** Attaches [files] as far as they fit. They're only read when the mail is sent. */
    fun addFiles(files: List<PlatformFile>) {
        if (sendState.value == SyncState.Syncing || isAddingFiles) return
        isAddingFiles = true
        adding = viewModelScope.launch {
            val errors = files.mapNotNull { file ->
                errorMessageOf("The file can't be read") {
                    val added = outgoingFile(file)
                    check(draft.files.sumOf { it.size } + added.size <= MAX_FILES_SIZE) {
                        "\"${added.name}\" is too big: the files of one mail can take ${MAX_FILES_SIZE / (1024 * 1024)} MB together."
                    }
                    draft = draft.copy(files = draft.files + added)
                }
            }
            fileError = errors.joinToString("\n").ifEmpty { null }
            isAddingFiles = false
        }
    }

    fun filePickerFailed() {
        fileError = "The files can't be chosen. Try again."
    }

    fun removeFile(file: OutgoingFile) {
        fileError = null
        edit { it.copy(files = it.files - file) }
    }

    fun discard() {
        if (sendState.value != SyncState.Syncing) finish()
    }

    /** Sends the mail once, and finishes even if the editor is left meanwhile. If it fails, the text stays. */
    fun send(from: User) {
        if (sendState.value == SyncState.Syncing || isAddingFiles) return
        val mail = try {
            outgoingMail()
        } catch (e: IllegalArgumentException) {
            sendState.value = SyncState.Error(e.message.orEmpty())
            return
        }
        sendState.value = SyncState.Syncing
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            withContext(NonCancellable) {
                val error = errorMessageOf("Sending the mail failed") { mailSync.send(from, mail) }
                if (error == null) {
                    finish()
                    refreshSent(from)
                } else {
                    sendState.value = SyncState.Error(error)
                    events.trySend(EditorEvent.SHOW)
                }
            }
        }
    }

    /** Throws with a readable message when there's something to correct first. */
    private fun outgoingMail(): OutgoingMail {
        val [to, cc, bcc] = listOf(draft.to, draft.cc, draft.bcc).map(::parseRecipients)
        val invalid = to.invalid + cc.invalid + bcc.invalid
        require(invalid.isEmpty()) { "Not a mail address: " + invalid.take(5).joinToString { it.take(60) } }
        require((to.addresses + cc.addresses + bcc.addresses).isNotEmpty()) { "Add at least one recipient." }
        return OutgoingMail(to.addresses, cc.addresses, bcc.addresses, draft.subject, draft.body, draft.files)
    }

    /** Nobody waits for this, so a failure is left for the next fetch. */
    private suspend fun refreshSent(user: User) {
        if (user.provider == MailProvider.OUTLOOK) delay(3.seconds) // It accepts the mail first and then sends it.
        errorMessageOf("") { mailSync.refreshSent(user) }
    }

    private fun finish() {
        adding?.cancel()
        isAddingFiles = false
        fileError = null
        draft = MailDraft()
        sendState.value = SyncState.Idle
        events.trySend(EditorEvent.CLOSE)
    }
}

package fi.sulku.sulkumail

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import fi.sulku.sulkumail.data.model.AiSettings
import fi.sulku.sulkumail.data.remote.ai.AiClient
import fi.sulku.sulkumail.data.remote.ai.AiException
import fi.sulku.sulkumail.data.repositories.AiSettingsRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
class AiSettingsViewModel(
    private val repo: AiSettingsRepository,
    private val ai: AiClient,
) : ViewModel() {

    /** Null until loaded from storage. */
    val settings: StateFlow<AiSettings?>
        field = MutableStateFlow(null)

    val test: StateFlow<AiTest>
        field = MutableStateFlow<AiTest>(AiTest.Idle)

    private var testJob: Job? = null

    init {
        viewModelScope.launch { settings.value = repo.get() }
    }

    fun save(new: AiSettings) {
        settings.value = new
        viewModelScope.launch { repo.save(new) }
    }

    /** Sends a tiny prompt with [current], saved or not, so a setup can be tried before saving. */
    fun test(current: AiSettings) {
        testJob?.cancel()
        test.value = AiTest.Running
        testJob = viewModelScope.launch {
            test.value = try {
                AiTest.Done(ok = true, message = ai.complete(current, "Answer in one short sentence.", "Say hello."))
            } catch (e: AiException) {
                AiTest.Done(ok = false, message = e.message.orEmpty())
            }
        }
    }
}

sealed interface AiTest {
    data object Idle : AiTest
    data object Running : AiTest
    data class Done(val ok: Boolean, val message: String) : AiTest
}
